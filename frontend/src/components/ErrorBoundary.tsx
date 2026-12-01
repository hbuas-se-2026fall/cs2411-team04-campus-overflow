import { Component, type ErrorInfo, type ReactNode } from 'react';

interface Props {
  children: ReactNode;
  /**
   * 变化时自动清除错误态。
   *
   * <p>路由切换后不应该还停在上一页的崩溃界面上——本组件的兜底 UI 是整块替换 children 的，
   * 不重置的话用户点任何导航链接都只会看到同一个错误页，等于整站锁死。
   */
  resetKey?: string;
}

interface State {
  error: Error | null;
}

/**
 * 渲染期异常的兜底：接住子树里抛出的错误，显示错误摘要而不是白屏。
 *
 * <p>React 只允许 class 组件做 error boundary（`componentDidCatch` / `getDerivedStateFromError`），
 * 所以这里是全站唯一的 class 组件，其余一律函数组件。
 *
 * <p>注意它接不住事件处理器和异步回调里的错误——那类失败由各页面自己的 `ErrorState` 负责。
 *
 * <p>兜底界面也提供「重试」：一部分渲染异常是脏数据（后端某字段为 null、数组为空）引起的，
 * 清掉错误态重新渲染即可恢复；若是真正的代码 bug，会立刻再崩一次，此时提示用户换页面。
 * 与 `ErrorState` 的区别在重试的语义——那边重试的是「再发一次请求」，这边是「再渲染一次」。
 */
export class ErrorBoundary extends Component<Props, State> {
  state: State = { error: null };

  static getDerivedStateFromError(error: Error): State {
    return { error };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    // 生产环境没有控制台可看，但日志仍应落到浏览器控制台供报障时复制
    console.error('页面渲染出错：', error, info.componentStack);
  }

  componentDidUpdate(prevProps: Props) {
    if (this.state.error && prevProps.resetKey !== this.props.resetKey) {
      this.setState({ error: null });
    }
  }

  render() {
    const { error } = this.state;
    if (!error) return this.props.children;
    return (
      <div className="error-state" role="alert">
        <h2>页面出错了</h2>
        <p className="error">{error.message || '发生了未预期的错误'}</p>
        <p className="muted">
          可以先重试一次；若反复出现，请点上方导航去其他页面，并把浏览器控制台里的报错反馈给管理员。
        </p>
        <button className="primary" onClick={() => this.setState({ error: null })}>
          重试
        </button>
      </div>
    );
  }
}
