import { describe, expect, it } from 'vitest'
import { isIdColumn } from '../../shared/lib/columns'
import { fieldsOf, rowOf, type Field } from './fields'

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
    { column: 'Name', value: 'Kho' },
    { column: 'Point', value: '10.7731,106.7031' },
  ]
  const withValue = (column: string, value: string) => fields.map((field) => (field.column === column ? { column, value } : field))

  it('trims, and leaves out an added column without any text', () => {
    expect(rowOf([...fields, { column: ' ', value: '', added: true }])).toEqual({
      row: { Id: 'A', Name: 'Kho', Point: '10.7731,106.7031' },
    })
  })

  it.each([
    ['a value without a column', [...fields, { column: '', value: '5', added: true }], /chưa có tên cột/, 3],
    ['a column twice', [...fields, { column: 'Id', value: 'B', added: true }], /có hai lần/, 3],
    ['a column twice in other letters', [...fields, { column: 'NAME', value: 'B', added: true }], /có hai lần/, 3],
    ['an empty name', withValue('Name', ' '), /Tên không được để trống/, 1],
    ['an empty point', withValue('Point', ''), /Toạ độ cần/, 2],
    ['coordinates outside of the earth', withValue('Point', '95,105'), /Toạ độ cần/, 2],
    ['a place without a point', fields.slice(0, 2), /Toạ độ cần/, -1],
  ])('rejects %s and says where', (_, changed, problem, field) =>
    expect(rowOf(changed)).toEqual({ problem: expect.stringMatching(problem), field }),
  )

  it.each([
    [{ Mã: 'A', Tên: 'Kho', 'Toạ độ': '10,7731;106,7031' }],
    [{ Id: 'A', Name: 'Kho', Point: '106.7031,10.7731' }],
    [{ id: 'A', name: 'Kho', lat: '10,7731', lng: '106.7031' }],
    [{ id: 'A', name: 'Kho', point: '', lat: '10.7731', lng: '106.7031' }],
  ])('takes the columns of a file as the server does: %o', (row) => expect(rowOf(fieldsOf(row))).toEqual({ row }))
})
