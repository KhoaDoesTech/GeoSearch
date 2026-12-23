import { API } from './config'
import { areNumbers, fetchJson, isObject, STATUS_TIMEOUT_MS } from './http'
import type { PlaceResponse, RankedResponse, Source, Weights } from './types'

/** The server rejects longer queries. */
export const MAX_QUERY_LENGTH = 200
const SEARCH_TIMEOUT_MS = 15_000

type PriorityMode = 'top' | 'tie'

/** With which administrative units places are shown, by the codes of VietMap. */
export type DisplayType = '1' | '2' | '3' | '5' | '6'

/** What a search is limited and ordered by, besides the text. */
export interface SearchOptions {
  /** A valid "lat,lng" near which places rank higher, empty for none. */
  focus: string
  /** The id of a province of today, empty for all. */
  province: string
  /** Empty searches both. */
  source: Source | ''
  priority: Source | ''
  priorityMode: PriorityMode
  displayType: DisplayType
  /** How many results are shown at most. */
  limit: number
}

/** The query parameters of the weights, which only /api/v1/search accepts. */
export type WeightName =
  | 'text_weight'
  | 'phrase_weight'
  | 'distance_weight'
  | 'region_weight'
  | 'exact_weight'
  | 'half_distance_km'

/** The query parameters of a search. Those that would mean nothing are left out. */
export function parametersOf(text: string, options: SearchOptions): Record<string, string> {
  const { focus, province, source, priority, priorityMode, displayType, limit } = options
  return {
    text,
    display_type: displayType,
    limit: String(limit),
    ...(focus && { focus }),
    ...(province && { cityId: province, admin_new: 'true' }),
    ...(source && { sources: source }),
    // With a single source there is nothing to put first.
    ...(priority && !source && { priority, priority_mode: priorityMode }),
  }
}

const AUTOCOMPLETE = '/autocomplete'

/** The path on the server that the page calls for a search. */
export const autocompletePath = (text: string, options: SearchOptions) =>
  `${API}${AUTOCOMPLETE}?${new URLSearchParams(parametersOf(text, options))}`

const isPlaceResponse = (body: unknown) =>
  isObject(body) &&
  Array.isArray(body.results) &&
  isObject(body.total) &&
  'dataset_error' in body &&
  'vietmap_error' in body

/** The merged list of places of both sources. */
export function autocomplete(text: string, options: SearchOptions, signal: AbortSignal) {
  const parameters = new URLSearchParams(parametersOf(text, options))
  return fetchJson<PlaceResponse>(`${AUTOCOMPLETE}?${parameters}`, { signal }, SEARCH_TIMEOUT_MS, isPlaceResponse)
}

/** The same list with how each result was ranked. */
export function searchRanked(
  text: string,
  options: SearchOptions,
  weights: Partial<Record<WeightName, string>>,
  signal: AbortSignal,
) {
  const parameters = new URLSearchParams({ ...parametersOf(text, options), ...weights })
  return fetchJson<RankedResponse>(
    `/search?${parameters}`,
    { signal },
    SEARCH_TIMEOUT_MS,
    (body) => isPlaceResponse(body) && isObject((body as RankedResponse).weights),
  )
}

/** The weights that the server uses when a request sends none. */
export function getWeights(signal?: AbortSignal) {
  const names = ['text', 'phrase', 'distance', 'region', 'exact', 'half_distance_km']
  return fetchJson<Weights>(
    '/search/weights',
    { signal },
    STATUS_TIMEOUT_MS,
    (body) => isObject(body) && areNumbers(body, ...names),
  )
}
