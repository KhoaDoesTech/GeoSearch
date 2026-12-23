/** The shapes of the responses of the server. */

/** The places of the user's own data, or VietMap. */
export type Source = 'dataset' | 'vietmap'

/** Kinds of match, best first. */
export type MatchType = 'exact' | 'name' | 'full' | 'partial'

/** An administrative unit: type 0 is a province or city, 1 a district, 2 a ward. */
export interface Boundary {
  type: number
  id: number
  name: string
  prefix: string
  full_name: string
}

/** A place in the format of VietMap Autocomplete v4. What its source does not know is empty. */
interface PlaceInfo {
  ref_id: string | null
  /** From the focus in km. */
  distance: number | null
  address: string
  name: string
  /** Name and address in one text. */
  display: string
  boundaries: Boundary[]
  categories: string[]
  entry_points: { ref_id: string | null; name: string }[]
  /** The place with the administrative units before the merger, only for display type 5. */
  data_old: PlaceInfo | null
  /** The place with the units after the merger, only for display type 6. */
  data_new: PlaceInfo | null
}

/** One place of the data with every column. */
export type Row = Record<string, string>

export interface Place extends PlaceInfo {
  source: Source
  /** The Id column of the data, null for VietMap results. */
  id: string | null
  /** "lat,lng", null for VietMap results. */
  point: string | null
  /** All columns of the data, null for VietMap results. */
  payload: Row | null
}

export interface PlaceResponse<P extends Place = Place> {
  query: string
  results: P[]
  /** How many results each source had before the list was cut to the limit. */
  total: Record<Source, number>
  dataset_error: string | null
  vietmap_error: string | null
}

/** What a score is made of, each between 0 and 1. A null signal is not part of the score. */
export interface Signals {
  text: number
  phrase: number
  distance: number | null
  region: number | null
  exact: number | null
}

/** A place with how it was ranked. */
export interface RankedPlace extends Place {
  score: number
  match: MatchType
  signals: Signals
}

export interface Weights {
  text: number
  phrase: number
  distance: number
  region: number
  exact: number
  half_distance_km: number
}

export interface RankedResponse extends PlaceResponse<RankedPlace> {
  weights: Weights
}

export interface DatasetStatus {
  places: number
  /** ISO time of the last change, null while nothing was loaded. */
  updated_at: string | null
  /** Where changes made on this page are kept. */
  storage: 'server' | 'database' | 'memory'
  /** Whether there is an import folder or a database, which can be read again. */
  has_source: boolean
  /** The files of the import folder that are read in addition. */
  files: string[]
  /** ISO time the files or database were last read, null before that or without them. */
  synced_at: string | null
  /** Why they could not be read the last time, null when they could. */
  sync_error: string | null
  /** Rows of the files or database that cannot be used. */
  skipped_rows: number
  /** The largest file in bytes that the server takes. */
  max_file_size: number
}

interface SkippedRow {
  /** 0 stands for a whole file that could not be read. */
  row: number
  reason: string
}

export interface DatasetChange {
  /** How many places there are after the change. */
  places: number
  added: number
  replaced: number
  removed: number
  /** How many rows could not be used. Only the first of them are in skipped_rows. */
  skipped: number
  skipped_rows: SkippedRow[]
}

export interface ServerInfo {
  version: string
  /** Whether the server has a VietMap key. */
  vietmap_enabled: boolean
  /** Whether changing the data needs the admin key. */
  admin_key_required: boolean
  api_docs_enabled: boolean
}
