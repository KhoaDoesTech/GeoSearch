import { Component, type ReactNode } from 'react'

/** Shows a message instead of the blank page that React leaves when something cannot be displayed. */
export class ErrorBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false }

  static getDerivedStateFromError() {
    return { failed: true }
  }

  render() {
    if (!this.state.failed) return this.props.children
    return (
      <div className="crash" role="alert">
        <h1>Trang không hiển thị được</h1>
        <p>Dữ liệu trên máy chủ không bị ảnh hưởng. Tải lại trang để tiếp tục.</p>
        <button type="button" className="button primary" onClick={() => location.reload()}>
          Tải lại trang
        </button>
      </div>
    )
  }
}
