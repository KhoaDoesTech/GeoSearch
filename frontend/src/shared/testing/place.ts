import type { Boundary, Place } from '../api/types'

/** A place for tests, with only what a test is about. */
export const placeOf = (place: Partial<Place>): Place => ({
  source: 'dataset',
  id: 'CH-001',
  ref_id: null,
  distance: null,
  address: '',
  name: '',
  display: '',
  boundaries: [],
  categories: [],
  entry_points: [],
  data_old: null,
  data_new: null,
  point: '10.7731,106.7031',
  payload: {},
  ...place,
})

export const boundaryOf = (type: number, prefix: string, name: string): Boundary => ({
  type,
  id: 1,
  name,
  prefix,
  full_name: `${prefix} ${name}`,
})
