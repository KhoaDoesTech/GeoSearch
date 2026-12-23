import { describe, expect, it } from 'vitest'
import type { DatasetStatus, PlaceResponse } from '../../shared/api/types'
import { boundaryOf, placeOf } from '../../shared/testing/place'
import { datasetNote, hasPlacesWithoutProvince, needsData, usesVietmap, vietmapProblem } from './notes'
import { DEFAULT_OPTIONS } from './options'

const STATUS: DatasetStatus = {
  places: 5,
  updated_at: null,
  storage: 'server',
  has_source: true,
  files: [],
  synced_at: '2026-01-01T00:00:00Z',
  sync_error: null,
  skipped_rows: 0,
  max_file_size: 1,
}

describe('usesVietmap', () => {
  const notSetUp = { vietmap_error: 'VietMap is not configured on the server.' } as PlaceResponse

  it('believes the server', () => {
    expect(usesVietmap(false, undefined)).toBe(false)
    expect(usesVietmap(true, notSetUp)).toBe(true)
  })

  it('finds out from the results of an older server', () => {
    expect(usesVietmap(undefined, undefined)).toBe(true)
    expect(usesVietmap(undefined, notSetUp)).toBe(false)
  })
})

describe('vietmapProblem', () => {
  it('explains a known reason and keeps the original', () => {
    const { message, detail } = vietmapProblem('VietMap rejected the API key of the server.', true)
    expect(message).toMatch(/^VietMap không nhận khoá/)
    expect(detail).toBe('VietMap rejected the API key of the server.')
  })

  it('has a message for a new reason', () => expect(vietmapProblem('?', false).message).toBe('VietMap chưa trả lời được.'))
})

describe('datasetNote', () => {
  it('says nothing when all is well or unknown', () => {
    expect(datasetNote(STATUS)).toBe('')
    expect(datasetNote(null)).toBe('')
  })

  it('tells no data, data that is being read, and data that could not be read apart', () => {
    expect(datasetNote({ ...STATUS, places: 0 })).toMatch(/^Chưa có địa điểm nào/)
    expect(datasetNote({ ...STATUS, places: 0, synced_at: null })).toMatch(/đang đọc/)
    expect(datasetNote({ ...STATUS, places: 0, sync_error: 'x' })).toMatch(/không tìm trong đó được/)
    expect(datasetNote({ ...STATUS, sync_error: 'x' })).toMatch(/dữ liệu cũ/)
  })
})

it('asks for data only when none is there and none on its way', () => {
  expect(needsData({ ...STATUS, places: 0 })).toBe(true)
  expect(needsData({ ...STATUS, places: 0, has_source: false, synced_at: null })).toBe(true)
  for (const status of [null, STATUS, { ...STATUS, places: 0, synced_at: null }, { ...STATUS, places: 0, sync_error: 'x' }]) {
    expect(needsData(status)).toBe(false)
  }
})

it('notices own places without a province only when one is chosen', () => {
  const chosen = { ...DEFAULT_OPTIONS, province: '11' }
  expect(hasPlacesWithoutProvince([placeOf({})], chosen)).toBe(true)
  expect(hasPlacesWithoutProvince([placeOf({})], DEFAULT_OPTIONS)).toBe(false)
  expect(hasPlacesWithoutProvince([placeOf({ boundaries: [boundaryOf(0, 'Tỉnh', 'An Giang')] })], chosen)).toBe(false)
})
