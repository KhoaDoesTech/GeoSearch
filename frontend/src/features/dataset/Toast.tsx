import { useLayoutEffect, useRef } from 'react'
import { ChangeNotice } from './ChangeNotice'
import type { DatasetNotice } from './useDataset'

/** The distance of the message from the lower edge, see .toast in dataset.css. */
const MARGIN_PX = 16

/**
 * The notice in the lower corner, where it moves nothing on the page. The page gets as much room below its content as it
 * is high, so that it never covers the last control.
 */
export function Toast(props: { notice: DatasetNotice; onDismiss: () => void; brief: boolean }) {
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
      <ChangeNotice {...props} />
    </div>
  )
}
