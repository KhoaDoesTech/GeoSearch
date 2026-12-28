import { expect, it } from 'vitest'
import { PROVINCES } from './provinces'

// Not a usual import, because the Docker build has only the folder of the page.
const [units] = Object.values(
  import.meta.glob<Record<string, { code: string; name: string }>>(
    '../../../../backend/src/main/resources/vietnam-admin/province.json',
    { import: 'default', eager: true },
  ),
)

it('has the provinces of the server', () => {
  expect(new Map(PROVINCES)).toEqual(new Map(Object.values(units).map(({ code, name }) => [code, name])))
})
