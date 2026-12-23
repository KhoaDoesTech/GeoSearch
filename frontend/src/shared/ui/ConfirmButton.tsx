import { useEffect, useRef } from 'react'
import { Popover } from './Popover'

interface Props {
  label: string
  question: string
  /** The button that answers yes. */
  confirm: string
  disabled: boolean
  onConfirm: () => void
}

/** A button that removes something. It asks once more, over the page, so that nothing moves away under the pointer. */
export function ConfirmButton({ label, disabled, ...question }: Props) {
  return (
    <Popover icon="trash" label={label} title={label} disabled={disabled} chevron={false}>
      {(close) => <Question {...question} onClose={close} />}
    </Popover>
  )
}

type QuestionProps = Pick<Props, 'question' | 'confirm' | 'onConfirm'> & { onClose: () => void }

function Question({ question, confirm, onConfirm, onClose }: QuestionProps) {
  const keep = useRef<HTMLButtonElement>(null)
  // Not with autoFocus, which would scroll the page to where the panel is before it has its place.
  useEffect(() => keep.current?.focus({ preventScroll: true }), [])
  return (
    <div className="message-body">
      <p>{question}</p>
      <div className="message-actions">
        <button
          type="button"
          className="button danger"
          onClick={() => {
            onClose()
            onConfirm()
          }}
        >
          {confirm}
        </button>
        <button ref={keep} type="button" className="button" onClick={onClose}>
          Giữ lại
        </button>
      </div>
    </div>
  )
}
