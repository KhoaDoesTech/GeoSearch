/** A plain decimal number, which both JavaScript and the server read in the same way. */
const DECIMAL = /^[+-]?(\d+\.?\d*|\.\d+)$/

/** A typed number, with a decimal comma as Vietnamese is written, or null when it is not a number. */
export function parseDecimal(text: string): number | null {
  const value = text.trim().replace(',', '.')
  return DECIMAL.test(value) ? Number(value) : null
}

/** Latitude or longitude, as the server requires. */
const DEGREES = /^[+-]?\d{1,3}(\.\d+)?$/

/**
 * The position as "lat,lng", or null when it is none on earth. There is no latitude beyond 90, so a text with one is
 * "lng,lat". Brackets and "10,5;106,7" with a decimal comma are fine too. The server reads positions in the same way.
 */
export function parsePoint(text: string): string | null {
  const plain = text.trim().replace(/^[([]|[)\]]$/g, '')
  const parts = (plain.includes(';') ? plain.replace(/,/g, '.').split(';') : plain.split(',')).map((part) => part.trim())
  if (parts.length !== 2 || !parts.every((part) => DEGREES.test(part))) return null
  const [lat, lng] = Math.abs(Number(parts[0])) > 90 ? parts.reverse() : parts
  return Math.abs(Number(lat)) <= 90 && Math.abs(Number(lng)) <= 180 ? `${lat},${lng}` : null
}
