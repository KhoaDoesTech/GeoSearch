import { useLayoutEffect, useRef } from 'react'
import { ChangeNotice } from './ChangeNotice'
import type { DatasetNotice } from './useDataset'

/** The distance of the message from the lower edge, see .toast in dataset.css. */
const MARGIN_PX = 16

/**
 * The notice in the lower corner, where the page has no place of its own for it. The page gets as much room below its
 * content as it is high, so that it never covers the last control.
 */
export function Toast({ notice, onDismiss }: { notice: DatasetNotice; onDismiss: () => void }) {
  const element = useRef<HTMLDivElement>(null)

  useLayoutEffect(() => {
    const root = document.documentElement.style
    const observer = new ResizeObserver(() => {
      root.setProperty('--toast-space', `${element.current!.offsetHeight + MARGIN_PX}px`)
    })
    observer.observe(element.current!)
    return () => {
      observer.disconnect()
      root.removeProperty('--toast-space')
    }
  }, [])

  return (
    <div ref={element} className="toast">
      <ChangeNotice notice={notice} onDismiss={onDismiss} brief />
    </div>
  )
}
