import { expect, it } from 'vitest'
import { parseRoute } from './routes'

it.each([
  ['', 'tim-kiem', ''],
  ['#du-lieu', 'du-lieu', ''],
  ['#/du-lieu', 'du-lieu', ''],
  ['#tich-hop/cham-diem', 'tich-hop', 'cham-diem'],
  ['#khac/cham-diem', 'tim-kiem', ''],
])('"%s" opens %s "%s"', (hash, area, view) => expect(parseRoute(hash)).toEqual({ area, view }))
