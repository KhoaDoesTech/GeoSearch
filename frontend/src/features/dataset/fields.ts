import type { Row } from '../../shared/api/types'
import { ALIASES, isIdColumn, keyOfColumn, valueOf, type Kind } from '../../shared/lib/columns'
import { parsePoint } from '../../shared/lib/numbers'

export interface Field {
  column: string
  value: string
  /** A column that the user adds, whose name is typed as well. */
  added?: boolean
  /** The Id of a place that exists: another Id would be another place. */
  fixed?: boolean
}

export const NEW_PLACE: Field[] = ['Id', 'Name', 'Address', 'Point'].map((column) => ({ column, value: '' }))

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
  if (!valueOf(row, 'id')) return { problem: 'Mã (Id) không được để trống.', kinds: ['id'] }
  if (!valueOf(row, 'name')) return { problem: 'Tên không được để trống.', kinds: ['name'] }
  return parsePoint(valueOf(row, 'point') || `${valueOf(row, 'lat')};${valueOf(row, 'lng')}`)
    ? null
    : { problem: 'Toạ độ cần có dạng vĩ độ,kinh độ. Ví dụ: 10.7731,106.7031', kinds: ['point', 'lat', 'lng'] }
}

export const fieldsOf = (row: Row): Field[] =>
  Object.entries(row).map(([column, value]) => ({ column, value, fixed: isIdColumn(column) }))

export function rowOf(fields: Field[]): { row: Row } | RowProblem {
  const row: Row = {}
  // The server takes "phone" and "Phone" for the same column.
  const names = new Set<string>()
  for (const [field, { column, value, added }] of fields.entries()) {
    const name = column.trim()
    if (added && !name && !value.trim()) continue
    if (!name) return { problem: `Giá trị “${value.trim()}” chưa có tên cột.`, field }
    if (names.has(name.toLowerCase())) return { problem: `Cột ${name} có hai lần. Hãy đổi tên hoặc bỏ một cột.`, field }
    names.add(name.toLowerCase())
    row[name] = value.trim()
  }
  const found = rowProblem(row)
  if (!found) return { row }
  const aliases = found.kinds.flatMap((kind) => ALIASES[kind])
  return { problem: found.problem, field: fields.findIndex(({ column }) => aliases.includes(keyOfColumn(column))) }
}
