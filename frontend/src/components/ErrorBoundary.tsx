import { Component } from 'react';
import type { ErrorInfo, ReactNode } from 'react';

interface Props {
  children: ReactNode;
}

interface State {
  error: Error | null;
}

/**
 * 全局错误边界。
 *
 * 原仓库**没有任何 ErrorBoundary**：任何组件在渲染期抛错（比如后端返回的形状
 * 与前端预期不符）都会让 React 卸载整棵树，用户看到的是一片空白页，
 * 控制台之外没有任何线索。
 *
 * 这里至少做到：不白屏、告诉用户发生了什么、给一个恢复动作。
 */
export default class ErrorBoundary extends Component<Props, State> {
  state: State = { error: null };

  static getDerivedStateFromError(error: Error): State {
    return { error };
  }

  componentDidCatch(error: Error, info: ErrorInfo): void {
    console.error('页面渲染出错：', error, info.componentStack);
  }

  private handleReset = () => {
    this.setState({ error: null });
  };

  render() {
    const { error } = this.state;
    if (!error) return this.props.children;

    return (
      <div className="error-boundary" role="alert">
        <h2>页面出错了</h2>
        <p className="error-boundary-msg">{error.message || String(error)}</p>
        <div className="error-boundary-actions">
          <button type="button" className="btn" onClick={this.handleReset}>
            重试
          </button>
          <button
            type="button"
            className="btn-ghost"
            onClick={() => window.location.reload()}
          >
            刷新页面
          </button>
        </div>
      </div>
    );
  }
}
