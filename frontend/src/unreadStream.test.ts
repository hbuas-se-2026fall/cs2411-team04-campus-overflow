import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { openUnreadStream } from './unreadStream';

/**
 * 假 EventSource：只实现被 `unreadStream.ts` 用到的那部分契约。
 *
 * <p>关键点是 `readyState`：真实的 `EventSource` 在正常断线重连时是 `CONNECTING`(0)，
 * 在彻底放弃（4xx、或 `close()` 之后）是 `CLOSED`(2)。客户端靠这个区分「还能救」和「别救了」，
 * 所以假实现必须能精确摆出这两个状态，否则测出来的行为是假的。
 */
class FakeEventSource {
  static readonly CONNECTING = 0;
  static readonly OPEN = 1;
  static readonly CLOSED = 2;

  static instances: FakeEventSource[] = [];

  readonly url: string;
  readyState = FakeEventSource.CONNECTING;
  onerror: (() => void) | null = null;
  closeCalled = false;
  private listeners = new Map<string, ((event: { data: string }) => void)[]>();

  constructor(url: string) {
    this.url = url;
    FakeEventSource.instances.push(this);
  }

  addEventListener(type: string, handler: (event: { data: string }) => void) {
    const list = this.listeners.get(type) ?? [];
    list.push(handler);
    this.listeners.set(type, list);
  }

  close() {
    this.closeCalled = true;
    this.readyState = FakeEventSource.CLOSED;
  }

  /** 模拟服务端推一条事件。 */
  emit(type: string, payload: unknown) {
    this.readyState = FakeEventSource.OPEN;
    for (const handler of this.listeners.get(type) ?? []) {
      handler({ data: JSON.stringify(payload) });
    }
  }

  /** 模拟一次断线（浏览器仍在自动重连）。 */
  failConnecting() {
    this.readyState = FakeEventSource.CONNECTING;
    this.onerror?.();
  }

  /** 模拟浏览器彻底放弃（例如 401）。 */
  failClosed() {
    this.readyState = FakeEventSource.CLOSED;
    this.onerror?.();
  }
}

describe('unreadStream', () => {
  let deltas: number[];
  let baselines: number[];
  let giveUps: string[];

  beforeEach(() => {
    FakeEventSource.instances = [];
    deltas = [];
    baselines = [];
    giveUps = [];
    vi.stubGlobal('EventSource', FakeEventSource);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  const open = () =>
    openUnreadStream({
      onDelta: (d) => deltas.push(d),
      onBaseline: (c) => baselines.push(c),
      onGiveUp: (reason) => giveUps.push(reason),
    });

  it('建连时打的是 /api/v1/notifications/stream', () => {
    open();
    expect(FakeEventSource.instances).toHaveLength(1);
    expect(FakeEventSource.instances[0].url).toBe('/api/v1/notifications/stream');
  });

  it('基线事件直接把红点设为服务端值', () => {
    open();
    FakeEventSource.instances[0].emit('baseline', { count: 3 });
    expect(baselines).toEqual([3]);
    expect(deltas).toEqual([]);
  });

  it('基线之后到达的增量逐条累加', () => {
    open();
    const source = FakeEventSource.instances[0];
    source.emit('baseline', { count: 3 });
    source.emit('unread', { delta: 1 });
    source.emit('unread', { delta: 1 });
    expect(baselines).toEqual([3]);
    expect(deltas).toEqual([1, 1]);
  });

  it('增量先于基线到达时不会丢：基线落地后补加进基线值', () => {
    open();
    const source = FakeEventSource.instances[0];
    // 网络乱序：先到两条增量，再到基线
    source.emit('unread', { delta: 1 });
    source.emit('unread', { delta: 1 });
    expect(deltas).toEqual([]);        // 还没基线，不急着改 UI
    source.emit('baseline', { count: 5 });
    // 5 + 2 = 7：不能是 5（丢了增量）也不能是 2（把基线丢了）
    expect(baselines).toEqual([7]);
  });

  it('补加只做一次：基线之后到来的增量不再计入 pending', () => {
    open();
    const source = FakeEventSource.instances[0];
    source.emit('unread', { delta: 1 });
    source.emit('baseline', { count: 5 });
    source.emit('unread', { delta: 1 });
    expect(baselines).toEqual([6]);
    expect(deltas).toEqual([1]);
  });

  it('连续断线超过上限就放弃并回调 onGiveUp', () => {
    open();
    const source = FakeEventSource.instances[0];
    source.emit('baseline', { count: 0 });

    for (let i = 0; i < 5; i += 1) {
      source.failConnecting();
    }
    expect(giveUps).toEqual([]);        // 5 次还没超上限

    source.failConnecting();            // 第 6 次
    expect(giveUps).toHaveLength(1);
    expect(giveUps[0]).toContain('5');
    expect(source.closeCalled).toBe(true);
  });

  it('收到服务端事件后重试计数归零：偶发断线不会累积到上限', () => {
    open();
    const source = FakeEventSource.instances[0];

    // 断 4 次 → 来一条事件 → 再断 4 次，总计 8 次断线但没有连续超限
    for (let i = 0; i < 4; i += 1) source.failConnecting();
    source.emit('baseline', { count: 0 });
    for (let i = 0; i < 4; i += 1) source.failConnecting();

    expect(giveUps).toEqual([]);
  });

  it('浏览器彻底关闭连接时立刻放弃，不浪费重试次数', () => {
    open();
    const source = FakeEventSource.instances[0];

    source.failClosed();

    expect(giveUps).toHaveLength(1);
    expect(giveUps[0]).toContain('关闭');
    expect(source.closeCalled).toBe(true);
  });

  it('close() 之后不再回调任何 handler', () => {
    const stream = open();
    const source = FakeEventSource.instances[0];
    stream.close();

    source.emit('baseline', { count: 9 });
    source.failConnecting();

    expect(baselines).toEqual([]);
    expect(giveUps).toEqual([]);
    expect(source.closeCalled).toBe(true);
  });

  it('close() 幂等：重复调用不会抛异常', () => {
    const stream = open();
    expect(() => {
      stream.close();
      stream.close();
    }).not.toThrow();
  });

  it('放弃后 close() 仍安全（组件卸载与放弃可能同时发生）', () => {
    const stream = open();
    FakeEventSource.instances[0].failClosed();

    expect(() => stream.close()).not.toThrow();
    expect(giveUps).toHaveLength(1);    // 放弃只报一次
  });

  describe('载荷容错（评审 P3-4）', () => {
    /** 直接投递原始字符串，绕过 emit 的 JSON.stringify。 */
    const emitRaw = (source: FakeEventSource, type: string, data: string) => {
      (source as unknown as { listeners: Map<string, ((e: { data: string }) => void)[]> })
        .listeners.get(type)
        ?.forEach((h) => h({ data }));
    };

    it('基线载荷不是合法 JSON 时跳过，不抛异常也不改红点', () => {
      open();
      const source = FakeEventSource.instances[0];

      expect(() => emitRaw(source, 'baseline', '<html>502 Bad Gateway</html>')).not.toThrow();
      expect(baselines).toEqual([]);
    });

    it('基线缺 count 字段时跳过，不能把红点设成 NaN', () => {
      open();
      const source = FakeEventSource.instances[0];

      emitRaw(source, 'baseline', '{"other":1}');
      expect(baselines).toEqual([]);
    });

    it('count 不是有限数字时跳过（null / 字符串 / NaN 都不算数）', () => {
      open();
      const source = FakeEventSource.instances[0];

      emitRaw(source, 'baseline', '{"count":null}');
      emitRaw(source, 'baseline', '{"count":"3"}');
      emitRaw(source, 'baseline', '{"count":null}');
      expect(baselines).toEqual([]);

      emitRaw(source, 'baseline', '{"count":4}');
      expect(baselines).toEqual([4]);     // 好载荷照常生效
    });

    it('增量载荷坏掉时跳过，但基线仍然被认作已到达', () => {
      open();
      const source = FakeEventSource.instances[0];

      emitRaw(source, 'unread', 'not-json');
      expect(deltas).toEqual([]);

      source.emit('baseline', { count: 2 });
      // 坏增量不该被攒进 pendingDelta
      expect(baselines).toEqual([2]);

      source.emit('unread', { delta: 1 });
      expect(deltas).toEqual([1]);        // 好增量照常累加
    });
  });
});
