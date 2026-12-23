import { describe, expect, it } from 'vitest'
import { formatDateTime, formatDistance, formatFileSize, formatInput, formatNumber, formatScore } from './format'

describe('numbers', () => {
  it('are written the Vietnamese way', () => {
    expect(formatNumber(12345.5)).toBe('12.345,5')
    expect(formatScore(1)).toBe('1,00')
  })

  it('have no thousands separator in a field', () => {
    expect(formatInput(100000.5)).toBe('100000,5')
  })
})

describe('formatDistance', () => {
  it.each([
    [0, '0 m'],
    [0.4567, '457 m'],
    [0.9996, '1 km'],
    [1.25, '1,3 km'],
    [12.4, '12 km'],
  ])('%d km is %s', (km, text) => expect(formatDistance(km)).toBe(text))
})

describe('formatFileSize', () => {
  it.each([
    [1, '1 KB'],
    [2048, '2 KB'],
    [1.5 * 1024 * 1024, '1,5 MB'],
  ])('%d bytes are %s', (bytes, text) => expect(formatFileSize(bytes)).toBe(text))
})

describe('formatDateTime', () => {
  it('shows a time in the zone of the user', () => {
    expect(formatDateTime(new Date(2026, 0, 31, 9, 5).toISOString())).toMatch(/09:05.*31\/0?1\/2026/)
  })

  it.each([null, undefined, '', 'no date'])('is empty for %s', (value) => expect(formatDateTime(value)).toBe(''))
})
