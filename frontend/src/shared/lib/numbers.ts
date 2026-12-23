/** A plain decimal number, which both JavaScript and the server read in the same way. */
const DECIMAL = /^[+-]?(\d+\.?\d*|\.\d+)$/

/** A typed number, with a decimal comma as Vietnamese is written, or null when it is not a number. */
export function parseDecimal(text: string): number | null {
  const value = text.trim().replace(',', '.')
  return DECIMAL.test(value) ? Number(value) : null
}

/** Whether the text is "lat,lng" with both inside the range of the earth, as the server requires. */
export function isValidPoint(text: string): boolean {
  const parts = text.split(',').map((part) => part.trim())
  if (parts.length !== 2 || !parts.every((part) => DECIMAL.test(part))) return false
  const [lat, lng] = parts.map(Number)
  return Math.abs(lat) <= 90 && Math.abs(lng) <= 180
}
