import { expect, it } from 'vitest'
import { boundaryOf, placeOf } from '../../shared/testing/place'
import { examplesFrom } from './examples'

const HANOI = boundaryOf(0, 'Thành phố', 'Hà Nội')

it('shows the ways to search that the places allow', () => {
  const places = [
    placeOf({ name: 'Nhà Thuốc An Bình', address: 'Chợ Mơ' }),
    placeOf({ name: 'Nhà Thuốc Hồng Hà', address: '12 Trần Phú, Hà Nội', boundaries: [HANOI] }),
    placeOf({ name: 'Kho Lê Lợi' }),
  ]
  expect(examplesFrom(places)).toEqual([
    { way: 'Gõ không dấu', text: 'nha thuoc' },
    { way: 'Số nhà, tên đường', text: '12 Trần Phú' },
    { way: 'Tên kèm tỉnh, thành', text: 'nhà thuốc hà nội' },
  ])
})

it('does not speak of accents when there are none', () => {
  expect(examplesFrom([placeOf({ name: 'Depot North 1' })])).toEqual([{ way: 'Theo tên', text: 'depot north' }])
})

it('has none without places', () => expect(examplesFrom([])).toEqual([]))
