import { expect, it } from 'vitest'
import { placeOf } from '../testing/place'
import { keyOf, otherColumns, samePlace, titleOf } from './place'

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
  const place = placeOf({
    name: 'Kho 1',
    address: '1 Lê Lợi',
    point: '10.7,106.7',
    payload: { Id: 'CH-001', Name: 'Kho 1', Address: '1 Lê Lợi, Quận 1', Point: '10.7, 106.7', Lat: '10.7', Phone: '', Loại: 'Kho' },
  })
  expect(otherColumns(place)).toEqual([
    ['Address', '1 Lê Lợi, Quận 1'],
    ['Phone', ''],
    ['Loại', 'Kho'],
  ])
  expect(otherColumns(placeOf({ payload: null }))).toEqual([])
})

it('finds a place again after its name was changed, and never another one', () => {
  const before = placeOf({ source: 'dataset', id: 'A', name: 'Kho 1' })
  const after = placeOf({ source: 'dataset', id: 'A', name: 'Kho 2' })
  expect(samePlace([placeOf({ source: 'dataset', id: 'B', name: 'Kho 1' }), after], before)).toBe(after)
  expect(samePlace([placeOf({ source: 'vietmap', id: null, name: 'Kho 3' })], before)).toBeUndefined()
})
