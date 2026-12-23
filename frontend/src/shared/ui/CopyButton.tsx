import { useEffect, useRef, useState } from 'react'
import { copyText } from '../lib/clipboard'
import { Icon } from './Icon'

const RESULT_TIME_MS = 2_000

interface Props {
  text: string
  /** What the button says. */
  label?: string
  /** What is copied, for screen readers when the label does not say it. */
  what?: string
  primary?: boolean
}

/** Copies a text and says so in the same place, without changing its width. */
export function CopyButton({ text, label = 'Sao chép', what, primary }: Props) {
  const [result, setResult] = useState<'copied' | 'failed' | null>(null)
  const button = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    if (!result) return
    const timer = setTimeout(() => setResult(null), RESULT_TIME_MS)
    return () => clearTimeout(timer)
  }, [result])

  const said = result === 'copied' ? 'Đã chép' : result === 'failed' ? 'Chép lỗi' : ''
  return (
    <>
      <button
        ref={button}
        type="button"
        className={primary ? 'button primary copy' : 'button copy'}
        aria-label={what && `${label} ${what}`}
        onClick={async () => setResult((await copyText(text, button.current!)) ? 'copied' : 'failed')}
      >
        <Icon name={result === 'copied' ? 'check' : 'copy'} />
        {/* Both texts take their room, so that the button keeps the width of the longer one. */}
        <span className="swap" data-other={said ? label : 'Đã chép'}>
          {said || label}
        </span>
      </button>
      <span className="visually-hidden" role="status">
        {said}
      </span>
    </>
  )
}
