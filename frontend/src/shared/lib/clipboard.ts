/**
 * Copies a text. Browsers only offer the clipboard to pages on localhost or HTTPS, so on an address of the office network
 * the text goes through a field for a moment.
 *
 * @param near the field is put beside it, because outside of an open dialog nothing can take the focus
 */
export async function copyText(text: string, near: HTMLElement): Promise<boolean> {
  try {
    if (navigator.clipboard) {
      await navigator.clipboard.writeText(text)
      return true
    }
  } catch {
    // The browser refused, the field can still work.
  }
  const focused = document.activeElement
  const field = document.createElement('textarea')
  field.value = text
  field.className = 'visually-hidden'
  near.after(field)
  field.select()
  const copied = document.execCommand('copy')
  field.remove()
  if (focused instanceof HTMLElement) focused.focus({ preventScroll: true })
  return copied
}
