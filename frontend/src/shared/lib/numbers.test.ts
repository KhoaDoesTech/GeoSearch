import { describe, expect, it } from 'vitest'
import { parseDecimal, parsePoint } from './numbers'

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

describe('parsePoint', () => {
  it.each([
    ['10.7731,106.7031', '10.7731,106.7031'],
    [' 21.03 , 105.84 ', '21.03,105.84'],
    ['-90,180', '-90,180'],
    ['106.7031, 10.7731', '10.7731,106.7031'],
    ['10,7731;106,7031', '10.7731,106.7031'],
    ['(106.7031, 10.7731)', '10.7731,106.7031'],
    ['[106.7031; 10.7731]', '10.7731,106.7031'],
  ])('reads "%s"', (text, point) => expect(parsePoint(text)).toBe(point))

  it.each(['', '10.7731', '95,105', '10,7731,106,7031', '10;106;3', ';106', 'a,b', '.5,106', '10.,106'])('rejects "%s"', (text) =>
    expect(parsePoint(text)).toBeNull(),
  )
})
