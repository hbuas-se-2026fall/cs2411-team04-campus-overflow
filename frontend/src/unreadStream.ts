/**
 * 通知红点的 SSE 客户端。
 *
 * <p><b>为什么能直接用原生 `EventSource`：</b>本项目的会话凭证是 HttpOnly 的 `SESSION` Cookie
 * （`application.yml` 里 `server.servlet.session.cookie.http-only: true`），同源请求浏览器会自动携带，
 * 而 `EventSource` 不需要任何自定义头就能发出去。所以卡面坑 #2 里提到的「带不上就退回
 * `fetch` + `ReadableStream`」这条不适用——真要退回，代价是手写 SSE 分帧解析（`event:`/`data:`/
 * 空行分隔）与手动重连，而 `EventSource` 的重连、断点续传（`Last-Event-ID`）都是免费的。
 *
 * <p><b>为什么要自己数重试次数：</b>`EventSource` 内建自动重连，但它的退避是固定的（默认 3 秒），
 * 且**永远不会放弃**。后端重启、网络长期不通、或会话过期（`/stream` 返回 401）时，它会在每个打开的
 * 标签页上无限重连，把服务端打成一堵墙。卡面验收第 3 条要求「不产生重复连接」，光靠 `EventSource`
 * 做不到——所以这里加一个上限：连续失败 {@link MAX_RETRIES} 次就彻底关掉，交回轮询兜底。
 *
 * <p><b>为什么要处理「基线与增量乱序」：</b>建连时服务端先推一条 `baseline`（绝对未读数），之后才是
 * 一条条 `unread`（增量）。但两次网络事件没有顺序保证——如果增量先到、基线后到，直接
 * `setUnread(baseline)` 会把刚加上的增量覆盖掉，红点少 1。所以收到基线时若还有未结算的增量，
 * 就先攒着，等基线落地后再补加。
 */

/** 连续失败多少次后放弃 SSE、退回轮询。 */
const MAX_RETRIES = 5;

/**
 * 从事件里安全取出一个数字字段。
 *
 * <p>不能直接 `JSON.parse(...).count`：反代注入一段 HTML 错误页、服务端 500 返回纯文本、
 * 或将来某个中间件改了载荷形状时，`JSON.parse` 会抛异常打断事件回调，`count` 为 `undefined`
 * 则会让红点显示 `NaN`。两种都不该让一个显示用的小红点把页面搞坏，所以这里统一收口：
 * 解析失败、字段缺失、不是有限数字，一律返回 `null` 由调用方跳过这一条。
 *
 * <p>载荷形状与服务端的 `UnreadBaseline` / `UnreadDelta` 一一对应：前者 `{count}`，后者 `{delta}`。
 */
function readNumber(event: Event, field: 'count' | 'delta'): number | null {
  let parsed: unknown;
  try {
    parsed = JSON.parse((event as MessageEvent<string>).data);
  } catch {
    return null;
  }
  if (typeof parsed !== 'object' || parsed === null) return null;
  const value = (parsed as Record<string, unknown>)[field];
  return typeof value === 'number' && Number.isFinite(value) ? value : null;
}

export interface UnreadStreamHandlers {
  /** 收到增量：调用方按 `current + delta` 更新。 */
  onDelta: (delta: number) => void;
  /** 收到基线：调用方直接设为该值。 */
  onBaseline: (count: number) => void;
  /**
   * 放弃 SSE 时回调一次，参数是放弃原因（用于日志/调试，不要展示给用户）。
   * 调用方应在这里启动轮询兜底，否则红点会彻底停止更新。
   */
  onGiveUp: (reason: string) => void;
}

export interface UnreadStream {
  /** 主动关闭（组件卸载、登出）。关闭后不会再回调任何 handler。 */
  close: () => void;
}

/**
 * 建立未读数推送连接。
 *
 * @returns 一个句柄，调用方**必须**在卸载时 `close()`，否则重连定时器会一直活着
 */
export function openUnreadStream(handlers: UnreadStreamHandlers): UnreadStream {
  let source: EventSource | null = null;
  let retries = 0;
  let closed = false;
  /** 基线到达前先到的增量，等基线落地后再补加，避免被 setUnread(count) 覆盖。 */
  let pendingDelta = 0;
  let hasBaseline = false;

  const teardown = (reason: string) => {
    if (closed) return;
    closed = true;
    source?.close();
    source = null;
    handlers.onGiveUp(reason);
  };

  const connect = () => {
    if (closed) return;
    source = new EventSource('/api/v1/notifications/stream');

    source.addEventListener('baseline', (event) => {
      // close() 之后仍可能有已排队的事件被投递（浏览器事件队列与 close 之间没有同步保证）。
      // 组件已卸载时再 setState 会触发 React 警告，也可能把已重置的状态又改回旧值。
      if (closed) return;
      retries = 0;               // 收到任何一条服务端事件就说明链路是通的，重置退避
      const count = readNumber(event, 'count');
      // 载荷坏掉时不能当基线用：0 会把红点抹掉，NaN 会让 badge 显示「NaN」。
      // 直接跳过这一条，等下一次重连或 HTTP 对账纠正（评审 P3-4）。
      if (count === null) return;
      hasBaseline = true;
      handlers.onBaseline(count + pendingDelta);
      pendingDelta = 0;
    });

    source.addEventListener('unread', (event) => {
      if (closed) return;
      retries = 0;
      const delta = readNumber(event, 'delta');
      if (delta === null) return;
      if (hasBaseline) {
        handlers.onDelta(delta);
      } else {
        // 基线还没到：先攒着，等基线落地时一并补加
        pendingDelta += delta;
      }
    });

    source.onerror = () => {
      if (closed) return;
      // readyState === CLOSED 说明浏览器已经放弃（通常是 4xx，例如会话过期返回 401）。
      // 这种情况重连也没用，直接退轮询；CONNECTING 则是正常的断线自动重连，我们只数次数。
      if (source?.readyState === EventSource.CLOSED) {
        teardown('连接被关闭（可能是会话过期或服务端拒绝）');
        return;
      }
      retries += 1;
      if (retries > MAX_RETRIES) {
        teardown(`连续 ${MAX_RETRIES} 次重连失败`);
      }
    };
  };

  connect();

  return {
    close: () => {
      if (closed) return;
      closed = true;
      source?.close();
      source = null;
    },
  };
}
