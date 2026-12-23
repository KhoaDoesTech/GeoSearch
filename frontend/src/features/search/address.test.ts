import { describe, expect, it } from 'vitest'
import { boundaryOf, placeOf } from '../../shared/testing/place'
import { addressLines, areaNote } from './address'

const OLD = placeOf({ address: '1 Lê Lợi, Quận 1' })
const NEW = placeOf({ address: '1 Lê Lợi, Phường Sài Gòn' })

describe('addressLines', () => {
  it('puts the new address first, whichever of both is the main one', () => {
    const lines = [
      { label: 'Địa chỉ mới', address: NEW.address },
      { label: 'Địa chỉ cũ', address: OLD.address },
    ]
    expect(addressLines({ ...NEW, data_old: OLD })).toEqual(lines)
    expect(addressLines({ ...OLD, data_new: NEW })).toEqual(lines)
  })

  it('has no line without an address', () => {
    expect(addressLines(NEW)).toEqual([{ label: 'Địa chỉ', address: NEW.address }])
    expect(addressLines(placeOf({}))).toEqual([])
  })
})

describe('areaNote', () => {
  const ward = boundaryOf(2, 'Phường', 'Bến Nghé')
  const district = boundaryOf(1, 'Quận', '1')

  it('recognises an old address by its district', () => {
    expect(areaNote(placeOf({ boundaries: [ward, district] }), false)).toMatch(/trước 01\/07\/2025/)
    expect(areaNote(placeOf({ boundaries: [ward] }), false)).toBe('Phường Bến Nghé.')
  })

  it('says when the address names no unit, or the other address is not known', () => {
    expect(areaNote(placeOf({}), true)).toMatch(/không ghi rõ/)
    expect(areaNote(placeOf({ boundaries: [ward] }), true)).toMatch(/Chưa tra được/)
  })
})
