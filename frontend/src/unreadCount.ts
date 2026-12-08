/**
 * 未读数的纯函数归约器。
 *
 * <p><b>为什么单独抽出来：</b>红点的值有三个来源——SSE 增量（`+1` / `-n`）、建连基线（绝对数）、
 * 以及页内信号与 120 秒对账触发的 HTTP 绝对数。三者的到达顺序没有保证，混在组件里既难读也难测。
 * 这里把「怎么算下一次的值」抽成纯函数，组件只负责接线。
 *
 * <p>复审意见（PR #104）指出两条真实风险，对应下面两个函数：
 * <ul>
 *   <li>绝对数先落地、负数增量后到时，`n + delta` 会变负。徽章只在 `> 0` 时显示，负值会让红点
 *       直接消失，而且后续的 `+1` 从 -2 加到 -1 仍然不显示，要等下一次对账才恢复。</li>
 *   <li>绝对数请求在途期间若有增量到达，这份绝对数是否已经包含那条增量是不确定的
 *       （服务端推增量发生在事务提交<b>之前</b>，并发的 `countUnread` 可能看到也可能看不到），
 *       拿它覆盖当前值会引入 ±1 误差，方向还不确定。</li>
 * </ul>
 */

/**
 * 把未读数收敛到「非负有限数」。
 *
 * <p>负数会让徽章消失（渲染条件是 `unread > 0`），`NaN` 会让徽章直接显示 `NaN`。
 * 两种都不该由一个显示用的红点把界面搞坏，所以所有写入路径统一过这里。
 */
export function clampUnread(value: number): number {
  if (!Number.isFinite(value)) return 0;
  return Math.max(0, value);
}

/**
 * 应用一条增量。
 *
 * <p>钳到 0 而不是保留负值：见文件头第一条风险。代价是「本该是 1 但绝对数偏旧」时会被压成 0，
 * 这个残差由 {@link canAcceptAbsolute} 尽量挡在源头，剩下的交给 120 秒对账收敛。
 */
export function applyDelta(current: number, delta: number): number {
  return clampUnread(current + delta);
}

/**
 * 这次绝对数响应还能不能拿来覆盖当前值。
 *
 * <p>判据是「请求发出到响应落地之间有没有增量插进来」。有，说明这份绝对数与当前状态之间
 * 差了几个增量、方向如何都不确定（可能少算也可能多算），覆盖只会引入误差；没有，说明
 * 它是干净的，可以直接用。
 *
 * <p>放弃的那次不会让红点停住：增量本身已经落在状态里，下一次对账或重连基线会收敛。
 *
 * @param deltaCountAtRequest 请求发出那一刻收到的增量事件总数
 * @param deltaCountNow       响应落地这一刻收到的增量事件总数
 */
export function canAcceptAbsolute(deltaCountAtRequest: number, deltaCountNow: number): boolean {
  return deltaCountAtRequest === deltaCountNow;
}
