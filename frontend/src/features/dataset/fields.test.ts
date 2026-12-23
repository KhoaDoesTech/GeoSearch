import { describe, expect, it } from 'vitest'
import { fieldsOf, isIdColumn, rowOf, type Field } from './fields'

it.each(['Id', 'ID', 'Mã', 'ma'])('%s is the column of the Id', (column) => expect(isIdColumn(column)).toBe(true))
it.each(['Name', 'Mã vùng', 'Paid'])('%s is another column', (column) => expect(isIdColumn(column)).toBe(false))

it('does not let the Id of a place be changed', () => {
  expect(fieldsOf({ Id: 'A', Name: 'Kho' })).toEqual([
    { column: 'Id', value: 'A', fixed: true },
    { column: 'Name', value: 'Kho', fixed: false },
  ])
})

describe('rowOf', () => {
  const fields: Field[] = [
    { column: 'Id', value: ' A ' },
    { column: 'Point', value: '10.7731,106.7031' },
  ]

  it('trims, and leaves out an added column without any text', () => {
    expect(rowOf([...fields, { column: ' ', value: '', added: true }], true)).toEqual({
      row: { Id: 'A', Point: '10.7731,106.7031' },
    })
  })

  it.each([
    ['a value without a column', { column: '', value: '5', added: true }, /chưa có tên cột/],
    ['a column twice', { column: 'Id', value: 'B', added: true }, /có hai lần/],
  ])('rejects %s', (_, field, problem) =>
    expect(rowOf([...fields, field], true)).toEqual({ problem: expect.stringMatching(problem) }),
  )

  it('checks the coordinates of a new place, but not those of a file with other columns', () => {
    const swapped = [{ column: 'Point', value: '106.7031,10.7731' }]
    expect(rowOf(swapped, true)).toHaveProperty('problem')
    expect(rowOf(swapped, false)).toHaveProperty('row')
  })
})
