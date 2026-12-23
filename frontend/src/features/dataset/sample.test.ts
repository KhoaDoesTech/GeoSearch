import { expect, it } from 'vitest'
import { isValidPoint } from '../../shared/lib/numbers'
import { sampleFile } from './sample'

it('is a file that Excel and the server read', async () => {
  const bytes = new Uint8Array(await sampleFile().arrayBuffer())
  expect([...bytes.slice(0, 3)]).toEqual([0xef, 0xbb, 0xbf])
  const [head, ...rows] = new TextDecoder().decode(bytes).trimEnd().split('\r\n')
  expect(head).toBe('Id,Name,Address,Point')
  expect(rows).toHaveLength(3)
  for (const row of rows) expect(isValidPoint(row.match(/"([\d.]+,[\d.]+)"/)![1])).toBe(true)
})
