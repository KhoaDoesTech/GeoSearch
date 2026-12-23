import { useLayoutEffect, useRef, type ReactNode } from 'react'
import { Icon } from './Icon'

interface Props {
  title: string
  /** What to know before pressing one of the buttons, above them. */
  notice?: ReactNode
  /** Buttons that stay at the lower edge. */
  footer?: ReactNode
  onClose: () => void
  children: ReactNode
}

/**
 * A panel over the page. It is a modal dialog, so nothing can cover it, the focus stays inside and Escape closes it.
 */
export function Sheet({ title, notice, footer, onClose, children }: Props) {
  const dialog = useRef<HTMLDialogElement>(null)

  // Before the dialog leaves the page, because closing it gives the focus back to what opened it.
  useLayoutEffect(() => {
    const element = dialog.current!
    element.showModal()
    return () => element.close()
  }, [])

  return (
    <dialog
      ref={dialog}
      className="sheet"
      aria-label={title}
      onCancel={(event) => {
        event.preventDefault()
        onClose()
      }}
      // On the dialog itself is beside its content. A click would also come from text selected up to the outside.
      onMouseDown={(event) => event.target === dialog.current && onClose()}
    >
      <div className="sheet-content">
        <header>
          <h2>{title}</h2>
          <button type="button" className="button plain square" aria-label="Đóng" onClick={onClose}>
            <Icon name="close" />
          </button>
        </header>
        <div className="sheet-body">{children}</div>
        {notice && <div className="sheet-notice">{notice}</div>}
        {footer && <footer>{footer}</footer>}
      </div>
    </dialog>
  )
}
