import type { Place, Source } from '../api/types'

export const SOURCE_LABELS: Record<Source, string> = { dataset: 'Dữ liệu riêng', vietmap: 'VietMap' }

export const titleOf = ({ name, address }: Pick<Place, 'name' | 'address'>) => name || address || 'Chưa có tên'

/** Stays the same when the search is loaded again, also with addresses written in another way. */
export function keyOf({ source, id, ref_id, address, name, point }: Place): string {
  return [source, id ?? ref_id ?? address, name, point].join('|')
}

/** The same place in a newer list. One of the user's own keeps its Id when its name or point was changed. */
export const samePlace = (places: Place[], chosen: Place): Place | undefined =>
  places.find((place) => keyOf(place) === keyOf(chosen)) ??
  places.find(({ source, id }) => id !== null && id === chosen.id && source === chosen.source)

/** The columns of the user's file that are not shown as the name, address or point of the place anyway. */
export function otherColumns({ id, name, address, point, payload }: Place): [column: string, value: string][] {
  const compact = (value: string) => value.replace(/\s/g, '')
  const shown = new Set([id, name, address, point, ...(point ?? '').split(',')].map((value) => compact(value ?? '')))
  return Object.entries(payload ?? {}).filter(([, value]) => value === '' || !shown.has(compact(value)))
}
