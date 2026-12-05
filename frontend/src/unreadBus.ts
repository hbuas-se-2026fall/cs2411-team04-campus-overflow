/**
 * 未读数变更的页内广播。
 *
 * <p><b>为什么需要它：</b>改造后红点只在两处变化——SSE 推送的增量、以及每 120 秒一次的绝对数对账。
 * 用户点「全部标记为已读」时，服务端确实会推 {@code -affected}，但如果此刻 SSE 正好没连上
 * （浏览器不支持、被反代缓冲、连续重连失败已退回轮询、或会话刚过期），这条推送就到不了，
 * 红点要等下一次对账才降——最长两分钟，用户会以为按钮没生效。
 *
 * <p><b>为什么用绝对数重取而不是自己算减法：</b>页面只知道「标记已读这个动作发生了」，
 * 不知道服务端实际影响了几条（可能本来就都读过了，affected = 0）。自己减会和 SSE 推来的
 * 负数增量叠加，减两次。所以这里只发一个「变了」的信号，由顶栏去拉一次准确值——绝对数覆盖，
 * 与增量事件到达的先后顺序无关，天然收敛。
 *
 * <p>用 {@code window} 事件而不是 Context：顶栏（{@code Header}）在 {@code App} 里、
 * 通知页在路由深处，两者没有父子关系；为这一个信号引入一层 Context 或状态库不划算，
 * 而原生事件不需要任何依赖、也天然跨组件。
 */
const EVENT_NAME = 'co:unread-changed';

/** 广播「未读数可能变了」，由发生写操作的一方调用。 */
export function notifyUnreadChanged(): void {
  window.dispatchEvent(new Event(EVENT_NAME));
}

/**
 * 订阅未读数变更。
 *
 * @returns 取消订阅的函数，调用方**必须**在卸载时调用，否则监听器会随路由切换累积
 */
export function onUnreadChanged(handler: () => void): () => void {
  window.addEventListener(EVENT_NAME, handler);
  return () => window.removeEventListener(EVENT_NAME, handler);
}
