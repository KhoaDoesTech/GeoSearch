import type { ReactNode } from 'react'
import { CopyButton } from '../../shared/ui/CopyButton'

interface Props {
  title: string
  head?: ReactNode
  code: string
  /** Whether long lines break, or the block scrolls. */
  wrap?: boolean
}

export function CodeBlock({ title, head, code, wrap }: Props) {
  return (
    <div className="code-block">
      <div className="code-head">
        {head ?? <h3>{title}</h3>}
        <CopyButton text={code} what={title} />
      </div>
      <pre className={wrap ? 'wrapped' : undefined} tabIndex={0} aria-label={title}>
        <code>{code}</code>
      </pre>
    </div>
  )
}
