import { expect, it } from 'vitest'
import { withoutTrailingSlash } from './config'

it.each([
  ['', ''],
  ['https://api.example.com', 'https://api.example.com'],
  [' https://example.com/geo// ', 'https://example.com/geo'],
])('"%s" becomes "%s"', (typed, url) => expect(withoutTrailingSlash(typed)).toBe(url))
