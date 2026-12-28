import { expect, it } from 'vitest'
import { placeOf } from '../testing/place'
import { keyOf, otherColumns, rowOfPlace, samePlace, titleOf } from './place'

it('is titled by its name, or else its address', () => {
  expect(titleOf({ name: 'Kho 1', address: '1 Lê Lợi' })).toBe('Kho 1')
  expect(titleOf({ name: '', address: '1 Lê Lợi' })).toBe('1 Lê Lợi')
  expect(titleOf({ name: '', address: '' })).toBe('Chưa có tên')
})

it('keeps its key when the address is written in another way', () => {
  expect(keyOf(placeOf({ address: 'Quận 1' }))).toBe(keyOf(placeOf({ address: 'Phường Sài Gòn' })))
})

it('has another key for another name of the same id', () => {
  expect(keyOf(placeOf({ name: 'Kho 1' }))).not.toBe(keyOf(placeOf({ name: 'Kho A' })))
})

it('lists only the columns that are not shown elsewhere', () => {
  const place = placeOf({ name: 'Kho 1', address: '1 Lê Lợi', point: '10.7,106.7' })
  const row = { Id: 'CH-001', Name: 'Kho 1', Address: '1 Lê Lợi, Quận 1', Point: '10.7, 106.7', Lat: '10.7', Phone: '', Loại: 'Kho' }
  expect(otherColumns(row, place)).toEqual([
    ['Address', '1 Lê Lợi, Quận 1'],
    ['Phone', ''],
    ['Loại', 'Kho'],
  ])
})

it('lists a position only when it is not the one of the place', () => {
  const place = placeOf({ point: '10.7,106.7' })
  expect(otherColumns({ Point: '10.70,106.700' }, place)).toEqual([])
  expect(otherColumns({ 'Vĩ độ': '10,70', 'Kinh độ': '106,70' }, place)).toEqual([])
  expect(otherColumns({ Point: '10.8,106.8' }, place)).toEqual([['Point', '10.8,106.8']])
})

it('knows which row of an id the place is', () => {
  const rows = [
    { Id: 'CH-001', Name: 'Kho 1', Address: 'A', Point: '10.7731,106.7031' },
    { Id: 'CH-001', Name: 'Kho cũ', Address: 'A', Point: '10.7731,106.7031' },
    { Id: 'CH-001', Name: 'Kho 1', Address: 'B', Point: '10.8,106.8' },
  ]
  expect(rowOfPlace(rows, placeOf({ name: 'Kho cũ', address: 'A' }))).toBe(rows[1])
  expect(rowOfPlace(rows, placeOf({ name: 'Kho 1', address: 'B', point: '10.8,106.8' }))).toBe(rows[2])
  expect(rowOfPlace([], placeOf({}))).toBeUndefined()
  const withOtherSpaces = [
    { Id: 'CH-001', Name: 'Q Mart' },
    { Id: 'CH-001', Name: 'QMart' },
  ]
  expect(rowOfPlace(withOtherSpaces, placeOf({ name: 'QMart' }))).toBe(withOtherSpaces[1])
  const withOtherName = [
    { Id: 'CH-001', Tên: 'Kho 1', Alias: 'Kho 2' },
    { Id: 'CH-001', Tên: 'Kho 2', Alias: 'Kho 1' },
  ]
  expect(rowOfPlace(withOtherName, placeOf({ name: 'Kho 2' }))).toBe(withOtherName[1])
})

it('knows the row by its position when the address is written in another way', () => {
  const rows = [
    { Id: 'K-1', Name: 'Kho', Address: '1 Lê Lợi, Quận 1', Lat: '10.7730', Lng: '106.7000' },
    { Id: 'K-1', Name: 'Kho', Address: '9 Trần Phú, Quận 5', Lat: '10.8010', Lng: '106.7110' },
  ]
  const place = placeOf({ name: 'Kho', address: '9 Trần Phú, Phường Chợ Quán', point: '10.801,106.711' })
  expect(rowOfPlace(rows, place)).toBe(rows[1])
})

it('finds a place again after its name was changed, and never another one', () => {
  const before = placeOf({ source: 'dataset', ref_id: 'A', name: 'Kho 1' })
  const after = placeOf({ source: 'dataset', ref_id: 'A', name: 'Kho 2' })
  expect(samePlace([placeOf({ source: 'dataset', ref_id: 'B', name: 'Kho 1' }), after], before)).toBe(after)
  expect(samePlace([placeOf({ source: 'vietmap', ref_id: 'A', name: 'Kho 3' })], before)).toBeUndefined()
})
