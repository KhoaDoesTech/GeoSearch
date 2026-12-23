import { useEffect, useId, useLayoutEffect, useRef, useState, type ReactNode } from 'react'
import { Icon, type IconName } from './Icon'

/** The panel keeps this distance to the edges of the window. */
const EDGE = 16

/** Up to where something beside the element can be seen. What is behind it would make its panel scroll sideways. */
function visibleRight(element: Element): number {
  let right = innerWidth - EDGE
  for (let parent = element.parentElement; parent && parent !== document.body; parent = parent.parentElement) {
    const style = getComputedStyle(parent)
    if (style.overflowX === 'visible') continue
    right = Math.min(right, parent.getBoundingClientRect().left + parent.clientWidth - parseFloat(style.paddingRight))
  }
  return right
}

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
  /** Whether the button shows that something opens below it. */
  chevron?: boolean
  /** @param close closes the panel and gives the focus back to its button */
  children: (close: () => void) => ReactNode
}

/** A button with a panel below it, over the page. */
export function Popover({ icon, label, title, active, disabled, kind = 'dialog', chevron = true, children }: Props) {
  const [open, setOpen] = useState(false)
  const anchor = useRef<HTMLDivElement>(null)
  const button = useRef<HTMLButtonElement>(null)
  const panel = useRef<HTMLDivElement>(null)
  const panelId = useId()

  function close() {
    setOpen(false)
    button.current?.focus()
  }

  // Moves the panel to the left where the window, or what clips it, ends before it does. Never higher than the window.
  useLayoutEffect(() => {
    if (!open) return
    const place = () => {
      const element = panel.current!
      const { left, bottom } = button.current!.getBoundingClientRect()
      element.style.left = `${Math.min(0, visibleRight(anchor.current!) - left - element.offsetWidth)}px`
      element.style.maxHeight = `${Math.max(200, innerHeight - EDGE - bottom)}px`
    }
    place()
    panel.current!.scrollIntoView({ block: 'nearest' })
    window.addEventListener('resize', place)
    return () => window.removeEventListener('resize', place)
  }, [open])

  // A click or a focus anywhere else, or Escape, closes the panel.
  useEffect(() => {
    if (!open) return
    const controller = new AbortController()
    const { signal } = controller
    const outside = (event: Event) => !anchor.current?.contains(event.target as Node) && setOpen(false)
    document.addEventListener('pointerdown', outside, { signal })
    document.addEventListener('focusin', outside, { signal })
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      // Otherwise a sheet around it would close as well.
      event.preventDefault()
      close()
    }
    document.addEventListener('keydown', onKeyDown, { signal })
    return () => controller.abort()
  }, [open])

  return (
    <div ref={anchor} className="popover-anchor">
      <button
        ref={button}
        type="button"
        className={active ? 'button active' : 'button'}
        aria-label={label === title ? undefined : `${title}: ${label}`}
        aria-haspopup={kind}
        aria-expanded={open}
        aria-controls={open ? panelId : undefined}
        // Not disabled, which would lose the focus.
        aria-disabled={disabled}
        onClick={() => !disabled && setOpen(!open)}
      >
        {icon && <Icon name={icon} />}
        <span className="ellipsis">{label}</span>
        {chevron && <Icon name="chevron" />}
      </button>
      {open && (
        // A press on its text gives it the focus, which would otherwise leave the panel and close it.
        <div ref={panel} id={panelId} className={`popover ${kind}`} role="group" aria-label={title} tabIndex={-1}>
          {children(close)}
        </div>
      )}
    </div>
  )
}
