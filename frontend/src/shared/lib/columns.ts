import type { Row } from '../api/types'
import { fold } from './text'

/** The names that the server takes for the columns that a place needs. */
export const ALIASES = {
  id: ['id', 'ma'],
  name: ['name', 'ten'],
  point: ['point', 'coordinates', 'toado'],
  lat: ['lat', 'latitude', 'vido'],
  lng: ['lng', 'lon', 'long', 'longitude', 'kinhdo'],
}

export type Kind = keyof typeof ALIASES

export const keyOfColumn = (column: string) => fold(column).replace(/[\s_-]+/g, '')

export const isIdColumn = (column: string) => ALIASES.id.includes(keyOfColumn(column))

/** Of several names for one column, the first alias counts. */
export function valueOf(row: Row, kind: Kind): string {
  const keys = Object.entries(row).map(([column, value]) => [keyOfColumn(column), value])
  return ALIASES[kind].map((alias) => keys.find(([key]) => key === alias)).find((found) => found)?.[1] ?? ''
}
