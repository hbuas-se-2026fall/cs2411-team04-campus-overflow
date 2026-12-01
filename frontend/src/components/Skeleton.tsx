/**
 * 骨架屏占位条。
 *
 * <p>刻意不引任何 UI 组件库（#63 卡面要求「不要引 UI 库，手写 CSS」）：几条灰色圆角条加一个
 * 呼吸动画就足以表达「内容正在加载」，为这点效果装一整套组件库不值得。线条宽度由
 * `styles.css` 里的 nth-child 规则交错，避免所有条一样宽看上去像一张表格。
 */
export function Skeleton({ lines = 3 }: { lines?: number }) {
  return (
    <div className="skeleton" aria-hidden="true">
      {Array.from({ length: Math.max(1, lines) }, (_, index) => (
        <div className="skeleton-line" key={index} />
      ))}
    </div>
  );
}

/**
 * 问题列表专用的骨架：`items` 张卡片形状，默认 5 张（#63 卡面要求「列表 5 条」）。
 *
 * <p>复用 `.qlist li` 的卡片外观，让骨架与真实列表尺寸一致，加载完成时不会跳一下。
 */
export function SkeletonList({ items = 5 }: { items?: number }) {
  return (
    <ul className="qlist" aria-hidden="true">
      {Array.from({ length: Math.max(1, items) }, (_, index) => (
        <li className="skeleton-qcard" key={index}>
          <Skeleton lines={3} />
        </li>
      ))}
    </ul>
  );
}
