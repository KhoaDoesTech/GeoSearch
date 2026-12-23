import { useEffect, useId, useLayoutEffect, useRef, useState, type ReactNode } from 'react'
import { PHONE, useMediaQuery } from '../lib/useMediaQuery'
import { Icon, type IconName } from './Icon'
import { Sheet } from './Sheet'

/** The panel keeps this distance to the edges of the window. */
const EDGE = 16

interface Props {
  icon?: IconName
  label: string
  /** Heads the panel. */
  title: string
  /** Whether what is set inside changes the results right now. */
  active?: boolean
  disabled?: boolean
  /** What opens, for screen readers. */
  kind?: 'listbox' | 'dialog'
  /** @param close closes the panel and gives the focus back to its button */
  children: (close: () => void) => ReactNode
}

/** A button with a panel below it, which is a sheet on a phone. */
export function Popover({ icon, label, title, active, disabled, kind = 'dialog', children }: Props) {
  const [open, setOpen] = useState(false)
  const phone = useMediaQuery(PHONE)
  const anchor = useRef<HTMLDivElement>(null)
  const button = useRef<HTMLButtonElement>(null)
  const panel = useRef<HTMLDivElement>(null)
  const panelId = useId()
  const floating = open && !phone

  function close() {
    setOpen(false)
    button.current?.focus()
  }

  // Moves the panel to the left where the window ends before it does, and never makes it higher than the window.
  useLayoutEffect(() => {
    if (!floating) return
    const place = () => {
      const element = panel.current!
      const { left, bottom } = button.current!.getBoundingClientRect()
      element.style.left = `${Math.min(0, innerWidth - EDGE - left - element.offsetWidth)}px`
      element.style.maxHeight = `${Math.max(200, innerHeight - EDGE - bottom)}px`
    }
    place()
    window.addEventListener('resize', place)
    return () => window.removeEventListener('resize', place)
  }, [floating])

  // A click or a focus anywhere else, or Escape, closes the panel.
  useEffect(() => {
    if (!floating) return
    const controller = new AbortController()
    const { signal } = controller
    const outside = (event: Event) => !anchor.current?.contains(event.target as Node) && setOpen(false)
    document.addEventListener('pointerdown', outside, { signal })
    document.addEventListener('focusin', outside, { signal })
    document.addEventListener('keydown', (event) => event.key === 'Escape' && close(), { signal })
    return () => controller.abort()
  }, [floating])

  return (
    <div ref={anchor} className="popover-anchor">
      <button
        ref={button}
        type="button"
        className={active ? 'button active' : 'button'}
        aria-label={label === title ? undefined : `${title}: ${label}`}
        aria-haspopup={kind}
        aria-expanded={open}
        aria-controls={floating ? panelId : undefined}
        disabled={disabled}
        onClick={() => setOpen(!open)}
      >
        {icon && <Icon name={icon} />}
        <span className="ellipsis">{label}</span>
        <Icon name="chevron" />
      </button>
      {floating && (
        <div ref={panel} id={panelId} className={`popover ${kind}`} role="group" aria-label={title}>
          {children(close)}
        </div>
      )}
      {open && phone && (
        <Sheet title={title} onClose={close}>
          {children(close)}
        </Sheet>
      )}
    </div>
  )
}
