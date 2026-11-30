/**
 * 请求失败时的兜底 UI：一句原因 + 一个「重试」按钮。
 *
 * <p>与 `ErrorBoundary` 分工不同：`ErrorBoundary` 接的是渲染期抛出的异常（代码 bug），
 * 这里接的是数据请求失败（网络断了、后端 500、权限不够这类正常可见的失败）。
 * 后者重试有意义，前者重试只会再崩一次。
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
