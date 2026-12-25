import { describe, expect, it } from 'vitest'
import { fold, highlighterFor, matches } from './text'

const marked = (query: string, text: string, whole?: string) =>
  highlighterFor(query)(text, whole)
    .filter((part) => part.marked)
    .map(({ part }) => part)

describe('fold', () => {
  it('removes accents and case', () => expect(fold('Đường Trần Phú')).toBe('duong tran phu'))
})

describe('matches', () => {
  it.each(['', 'chi minh', 'Hồ Chí', 'ho chi', 'hcm', ' HCM '])('finds a name with "%s"', (typed) => {
    expect(matches('Hồ Chí Minh', typed)).toBe(true)
  })

  it('does not find another name', () => {
    expect(matches('Hồ Chí Minh', 'ha noi')).toBe(false)
    expect(matches('Hồ Chí Minh', 'cm')).toBe(false)
  })
})

describe('highlighterFor', () => {
  it('marks words without regard to accents', () => {
    expect(marked('tran phu', 'Đường Trần Phú, Phường 5')).toEqual(['Trần', 'Phú'])
  })

  it('marks the start of a word that is still typed', () => {
    expect(marked('nha thu', 'Nhà Thuốc Hồng')).toEqual(['Nhà', 'Thuốc'])
  })

  it('leaves longer words alone when the place has the last word itself', () => {
    expect(marked('tran phu', 'Phường 5', 'Trần Phú, Phường 5')).toEqual([])
  })

  it.each(['mcsaomais', "mcsaomai's"])('marks a word with an apostrophe with "%s"', (typed) => {
    expect(marked(typed, 'McSaomai’s Trần Phú')).toEqual(['McSaomai’s'])
  })

  it('gives back the whole text', () => {
    const text = '  12/3 Lê Lợi – “Kho” Domino\'s '
    expect(highlighterFor('kho')(text).map(({ part }) => part).join('')).toBe(text)
  })

  it('marks nothing without a word', () => expect(marked(' , ', 'Lê Lợi')).toEqual([]))
})
