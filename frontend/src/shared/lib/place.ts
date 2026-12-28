import type { Place, Row, Source } from '../api/types'
import { ALIASES, keyOfColumn, valueOf } from './columns'
import { parsePoint } from './numbers'

export const SOURCE_LABELS: Record<Source, string> = { dataset: 'Dữ liệu riêng', vietmap: 'VietMap' }

export const titleOf = ({ name, address }: Pick<Place, 'name' | 'address'>) => name || address || 'Chưa có tên'

/** The Id of one of the user's own places, null for a VietMap result. */
export const ownIdOf = ({ source, ref_id }: Place) => (source === 'dataset' ? ref_id : null)

/** Stays the same when the search is loaded again, also with addresses written in another way. */
export function keyOf({ source, ref_id, address, name, point }: Place): string {
  return [source, ref_id ?? address, name, point].join('|')
}

/** The same place in a newer list. One of the user's own keeps its Id when its name or point was changed. */
export const samePlace = (places: Place[], chosen: Place): Place | undefined =>
  places.find((place) => keyOf(place) === keyOf(chosen)) ??
  places.find((place) => ownIdOf(place) !== null && ownIdOf(place) === ownIdOf(chosen))

const compact = (value: string) => value.normalize('NFKC').replace(/\s/g, '')
const shownOf = ({ ref_id, name, address, point }: Place) =>
  new Set([ref_id, name, address, point, ...(point ?? '').split(',')].map((value) => compact(value ?? '')))

/** The server returns coordinates without the zeros at their end. */
const positionOf = (row: Row) =>
  parsePoint(valueOf(row, 'point') || `${valueOf(row, 'lat')};${valueOf(row, 'lng')}`)?.split(',').map(Number).join(',')

/** The row of this place among those with its Id, which has one for each of its names. */
export function rowOfPlace(rows: Row[], place: Place): Row | undefined {
  const shown = shownOf(place)
  const same = (row: Row) => Object.values(row).filter((value) => value !== '' && shown.has(compact(value))).length
  const those = (among: Row[], fits: (row: Row) => boolean) => (among.some(fits) ? among.filter(fits) : among)
  const named = those(rows, (row) => valueOf(row, 'name') === place.name)
  return those(named, (row) => positionOf(row) === place.point).reduce<Row | undefined>(
    (best, row) => (best && same(best) >= same(row) ? best : row),
    undefined,
  )
}

/** The columns of the user's file that are not shown as the name, address or point of the place anyway. */
export function otherColumns(row: Row, place: Place): [column: string, value: string][] {
  const shown = shownOf(place)
  // The same position can be written in another way, such as 10.70 for 10.7.
  const positions = positionOf(row) === place.point ? [...ALIASES.point, ...ALIASES.lat, ...ALIASES.lng] : []
  return Object.entries(row).filter(
    ([column, value]) => value === '' || !(shown.has(compact(value)) || positions.includes(keyOfColumn(column))),
  )
}
