import type { ReactNode } from 'react'
import type { Problem } from '../api/errors'
import { Icon } from './Icon'

interface Props {
  tone: 'info' | 'warning' | 'error'
  problem: Problem
  /** Buttons that solve it. */
  children?: ReactNode
}

/** Something to know about what is below it. Only errors interrupt a screen reader. */
export function Message({ tone, problem: { message, detail }, children }: Props) {
  return (
    <div className={`message ${tone}`} role={tone === 'error' ? 'alert' : undefined}>
      {tone !== 'info' && <Icon name="warning" />}
      <div className="message-body">
        <p>{message}</p>
        {detail && <MoreDetail detail={detail} />}
        {children && <div className="message-actions">{children}</div>}
      </div>
    </div>
  )
}

/** The reason of the server, which is in English, folded away below the message. */
export function MoreDetail({ detail }: { detail: string }) {
  return (
    <details className="more-detail">
      <summary>Chi tiết kỹ thuật</summary>
      <p>{detail}</p>
    </details>
  )
}
