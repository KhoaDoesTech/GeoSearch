import type { Row } from '../../shared/api/types'
import { parsePoint } from '../../shared/lib/numbers'
import { fold } from '../../shared/lib/text'

/** One column of the place in the form. */
export interface Field {
  column: string
  value: string
  /** A column that the user adds, whose name is typed as well. */
  added?: boolean
  /** The Id of a place that exists: another Id would be another place. */
  fixed?: boolean
}

export const NEW_PLACE: Field[] = ['Id', 'Name', 'Address', 'Point'].map((column) => ({ column, value: '' }))

/** The names that the server takes for the columns that a place needs. */
const ALIASES = {
  id: ['id', 'ma'],
  name: ['name', 'ten'],
  point: ['point', 'coordinates', 'toado'],
  lat: ['lat', 'latitude', 'vido'],
  lng: ['lng', 'lon', 'long', 'longitude', 'kinhdo'],
}

const keyOfColumn = (column: string) => fold(column).replace(/[\s_-]+/g, '')

export const isIdColumn = (column: string) => ALIASES.id.includes(keyOfColumn(column))

type Kind = keyof typeof ALIASES

/** What has to be fixed, and the number of the field where. */
export interface RowProblem {
  problem: string
  field: number
}

/**
 * Why the server would skip this row, null when it takes it. It would then delete the place, or this name of it, because
 * the rows of a place are replaced together.
 */
function rowProblem(row: Row): { problem: string; kinds: Kind[] } | null {
  const keys = Object.entries(row).map(([column, value]) => [keyOfColumn(column), value])
  // Of several names for one column, the first alias counts.
  const valueOf = (kind: Kind) =>
    ALIASES[kind].map((alias) => keys.find(([key]) => key === alias)).find((found) => found)?.[1] ?? ''
  if (!valueOf('id')) return { problem: 'Mã (Id) không được để trống.', kinds: ['id'] }
  if (!valueOf('name')) return { problem: 'Tên không được để trống.', kinds: ['name'] }
  // A spreadsheet with a decimal comma writes "10,5;106,7", or has latitude and longitude on their own.
  const withDot = (value: string) => value.trim().replace(/^([+-]?\d+),(\d+)$/, '$1.$2')
  const point = valueOf('point')
  const pair = point ? point.split(';') : [valueOf('lat'), valueOf('lng')]
  return parsePoint(pair.length === 2 ? pair.map(withDot).join(',') : point)
    ? null
    : { problem: 'Toạ độ cần có dạng vĩ độ,kinh độ. Ví dụ: 10.7731,106.7031', kinds: ['point', 'lat', 'lng'] }
}

export const fieldsOf = (row: Row): Field[] =>
  Object.entries(row).map(([column, value]) => ({ column, value, fixed: isIdColumn(column) }))

/** The row of the form, or what has to be fixed before there is one. */
export function rowOf(fields: Field[]): { row: Row } | RowProblem {
  const row: Row = {}
  for (const [field, { column, value, added }] of fields.entries()) {
    const name = column.trim()
    if (added && !name && !value.trim()) continue
    if (!name) return { problem: `Giá trị “${value.trim()}” chưa có tên cột.`, field }
    if (Object.hasOwn(row, name)) return { problem: `Cột ${name} có hai lần. Hãy đổi tên hoặc bỏ một cột.`, field }
    row[name] = value.trim()
  }
  const found = rowProblem(row)
  if (!found) return { row }
  const names = found.kinds.flatMap((kind) => ALIASES[kind])
  return { problem: found.problem, field: fields.findIndex(({ column }) => names.includes(keyOfColumn(column))) }
}
