import { expect, it } from 'vitest'
import { DEFAULT_OPTIONS } from '../search/options'
import { curlOf, importCommandOf, javascriptOf, kotlinOf, swiftOf } from './code'

const absolute = (path: string) => `https://geo.example.com${path}`

it('writes the search as cURL', () => {
  expect(curlOf({ text: 'trần phú', options: DEFAULT_OPTIONS, absolute })).toBe(
    'curl "https://geo.example.com/api/v1/autocomplete?text=tr%E1%BA%A7n+ph%C3%BA&display_type=3&limit=20"',
  )
})

it('leaves nothing in cURL that a shell would run', () => {
  const code = curlOf({ text: '"$(id)`id`\\!', options: DEFAULT_OPTIONS, absolute })
  expect(code.slice('curl "'.length, -1)).not.toMatch(/["$`\\!]/)
})

it('writes the search as JavaScript that keeps the text', async () => {
  const text = `Kho "A" 'B' \\ \${x}`
  const code = javascriptOf({ text, options: DEFAULT_OPTIONS, absolute })
  const literal = code.match(/^ {2}text: (.+),$/m)![1]
  expect(new Function(`return ${literal}`)()).toBe(text)
  expect(code).toContain('fetch(`https://geo.example.com/api/v1/autocomplete?${parameters}`)')
})

it('writes the search for iPhone and Android with every character of the text', () => {
  const example = { text: 'Kho "A" \\ $x', options: DEFAULT_OPTIONS, absolute }
  expect(swiftOf(example)).toContain('URLQueryItem(name: "text", value: "Kho \\"A\\" \\\\ $x"),')
  expect(kotlinOf(example)).toContain('"text" to "Kho \\"A\\" \\\\ \\$x",')
  for (const code of [swiftOf(example), kotlinOf(example)]) {
    expect(code).toContain('https://geo.example.com/api/v1/autocomplete')
  }
})

it('names the server in the command only when it is another machine', () => {
  expect(importCommandOf(new URL('http://localhost:8080/'), true)).toBe('.\\geosearch.cmd import places.xlsx')
  expect(importCommandOf(new URL('https://geo.example.com/'), false)).toBe(
    './geosearch.sh import places.xlsx --url https://geo.example.com',
  )
  expect(importCommandOf(new URL('https://example.com/geo/'), false)).toMatch(/ --url https:\/\/example\.com\/geo$/)
})
