import { describe, expect, it } from 'vitest'
import { isValidPoint, parseDecimal } from './numbers'

describe('parseDecimal', () => {
  it.each([
    ['0,4', 0.4],
    [' 1.5 ', 1.5],
    ['-2', -2],
  ])('reads "%s"', (text, value) => expect(parseDecimal(text)).toBe(value))

  it.each(['', 'abc', '1e3', '0x10', '1,000,000', 'Infinity'])('rejects "%s"', (text) =>
    expect(parseDecimal(text)).toBeNull(),
  )
})

describe('isValidPoint', () => {
  it.each(['10.7731,106.7031', ' 21.03 , 105.84 ', '-90,180'])('takes "%s"', (text) =>
    expect(isValidPoint(text)).toBe(true),
  )

  it.each(['', '10.7731', '106.7031,10.7731', '10,7731,106,7031', 'a,b'])('rejects "%s"', (text) =>
    expect(isValidPoint(text)).toBe(false),
  )
})
