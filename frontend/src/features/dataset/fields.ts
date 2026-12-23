import type { Row } from '../../shared/api/types'
import { isValidPoint } from '../../shared/lib/numbers'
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

/** Whether a column holds the Id, by the names that the server takes for it. */
export function isIdColumn(column: string): boolean {
  return ['id', 'ma'].includes(fold(column).replace(/[\s_-]+/g, ''))
}

export const fieldsOf = (row: Row): Field[] =>
  Object.entries(row).map(([column, value]) => ({ column, value, fixed: isIdColumn(column) }))

/** The row of the form, or what has to be fixed before there is one. */
export function rowOf(fields: Field[], isNew: boolean): { row: Row } | { problem: string } {
  const row: Row = {}
  for (const { column, value, added } of fields) {
    const name = column.trim()
    if (added && !name && !value.trim()) continue
    if (!name) return { problem: `Giá trị “${value.trim()}” chưa có tên cột.` }
    if (Object.hasOwn(row, name)) return { problem: `Cột ${name} có hai lần. Hãy đổi tên hoặc bỏ một cột.` }
    row[name] = value.trim()
  }
  if (isNew && !isValidPoint(row.Point)) return { problem: 'Toạ độ cần có dạng vĩ độ,kinh độ. Ví dụ: 10.7731,106.7031' }
  return { row }
}
