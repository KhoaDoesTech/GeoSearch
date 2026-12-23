import { useEffect, useRef, useState } from 'react'

/**
 * A file dropped anywhere on the page. Without this the browser would open the file and leave the page.
 *
 * @returns whether a file is being dragged over the page
 */
export function useFileDrop(onDrop: (file: File) => void): boolean {
  const [dragging, setDragging] = useState(false)
  const handler = useRef(onDrop)
  handler.current = onDrop

  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    // Text dragged into a field is left to the browser.
    const hasFiles = (event: DragEvent) => event.dataTransfer?.types.includes('Files')
    window.addEventListener(
      'dragover',
      (event) => {
        if (!hasFiles(event)) return
        event.preventDefault()
        setDragging(true)
      },
      { signal },
    )
    window.addEventListener(
      'dragleave',
      // The pointer has left the window when it enters nothing.
      (event) => !event.relatedTarget && setDragging(false),
      { signal },
    )
    window.addEventListener(
      'drop',
      (event) => {
        if (!hasFiles(event)) return
        event.preventDefault()
        setDragging(false)
        // Only one file can be used, more would replace each other.
        const file = event.dataTransfer?.files[0]
        if (file) handler.current(file)
      },
      { signal },
    )
    return () => controller.abort()
  }, [])

  return dragging
}
