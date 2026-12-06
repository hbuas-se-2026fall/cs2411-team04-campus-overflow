import { describe, expect, it } from 'vitest';
import { applyDelta, canAcceptAbsolute, clampUnread } from './unreadCount';

/**
 * 复审建议 1（PR #104）的两条风险，对应下面两组用例：
 *
 * 1. 绝对数先落地、负数增量后到 → `n + delta` 变负，徽章消失且后续 +1 也不显示；
 * 2. 绝对数请求在途期间有增量插进来 → 这份绝对数是否已含该增量不确定，覆盖会引入 ±1 误差。
 */
describe('clampUnread', () => {
  it('保留正常值', () => {
    expect(clampUnread(0)).toBe(0);
    expect(clampUnread(7)).toBe(7);
  });

  it('负数收敛到 0', () => {
    expect(clampUnread(-1)).toBe(0);
    expect(clampUnread(-99)).toBe(0);
  });

  it('非有限数收敛到 0', () => {
    expect(clampUnread(Number.NaN)).toBe(0);
    expect(clampUnread(Number.POSITIVE_INFINITY)).toBe(0);
    expect(clampUnread(Number.NEGATIVE_INFINITY)).toBe(0);
  });

  it('小数不做取整（服务端只给整数，这里保持原样以免掩盖契约变化）', () => {
    expect(clampUnread(2.5)).toBe(2.5);
  });
});

describe('applyDelta', () => {
  it('正增量累加', () => {
    expect(applyDelta(0, 1)).toBe(1);
    expect(applyDelta(3, 2)).toBe(5);
  });

  it('负增量递减', () => {
    expect(applyDelta(5, -2)).toBe(3);
  });

  it('减到 0 为止，不会变负（复审建议 1 的核心场景）', () => {
    // 绝对数先落地成 0，随后 SSE 的 -2 到达
    expect(applyDelta(0, -2)).toBe(0);
    expect(applyDelta(1, -5)).toBe(0);
  });

  it('被钳到 0 之后，后续正增量能正常往上走', () => {
    // 未钳时会是 -2 → -1（仍然不显示）；钳住后从 0 → 1，红点立刻恢复
    expect(applyDelta(applyDelta(0, -2), 1)).toBe(1);
  });

  it('delta 为 0 时不变', () => {
    expect(applyDelta(4, 0)).toBe(4);
  });
});

describe('canAcceptAbsolute', () => {
  it('请求期间没有增量到达：接受', () => {
    expect(canAcceptAbsolute(3, 3)).toBe(true);
  });

  it('请求期间有增量到达：放弃（这份绝对数是否已含该增量不确定）', () => {
    expect(canAcceptAbsolute(3, 4)).toBe(false);
    expect(canAcceptAbsolute(3, 9)).toBe(false);
  });

  it('增量计数回退（组件重建）时也视为不可比：放弃', () => {
    expect(canAcceptAbsolute(5, 0)).toBe(false);
  });
});
