/**
 * 请求失败时的兜底 UI：一句原因 + 一个「重试」按钮。
 *
 * <p>与 `ErrorBoundary` 分工不同：`ErrorBoundary` 接的是渲染期抛出的异常，
 * 这里接的是数据请求失败（网络断了、后端 500、权限不够这类正常可见的失败）。
 * 两者的兜底界面都提供重试，区别在重试的语义：这里重试的是「再发一次请求」，
 * `ErrorBoundary` 那里重试的是「再渲染一次」——脏数据引起的渲染异常重渲染就能恢复。
 */
export function ErrorState({ message, onRetry }: { message: string; onRetry?: () => void }) {
  return (
    <div className="error-state" role="alert">
      <p className="error">加载失败：{message}</p>
      {onRetry && (
        <button className="primary" onClick={onRetry}>
          重试
        </button>
      )}
    </div>
  );
}
