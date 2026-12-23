const NUMBER = new Intl.NumberFormat('vi-VN')
const INPUT = new Intl.NumberFormat('vi-VN', { useGrouping: false })
const SCORE = new Intl.NumberFormat('vi-VN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const ONE_DECIMAL = new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 1 })
const NO_DECIMAL = new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 0 })
const DATE_TIME = new Intl.DateTimeFormat('vi-VN', {
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
})

export const formatNumber = (value: number) => NUMBER.format(value)

/** For numbers that are typed, where a dot is a decimal point and not a thousands separator. */
export const formatInput = (value: number) => INPUT.format(value)

export const formatScore = (score: number) => SCORE.format(score)

export function formatDistance(km: number): string {
  // Rounded first, so that 999.6 m reads 1 km and not 1000 m.
  const meters = Math.round(km * 1000)
  if (meters < 1000) return `${meters} m`
  return `${(km < 10 ? ONE_DECIMAL : NO_DECIMAL).format(km)} km`
}

export function formatFileSize(bytes: number): string {
  const kilobytes = bytes / 1024
  return kilobytes < 1000 ? `${formatNumber(Math.max(1, Math.round(kilobytes)))} KB` : `${ONE_DECIMAL.format(kilobytes / 1024)} MB`
}

/** An ISO time in the local time of the user, empty when there is none or it cannot be read. */
export function formatDateTime(iso: string | null | undefined): string {
  const date = new Date(iso ?? '')
  return Number.isNaN(date.getTime()) ? '' : DATE_TIME.format(date)
}
