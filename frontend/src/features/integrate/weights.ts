import type { WeightName } from '../../shared/api/search'
import type { RankedPlace, Signals, Weights } from '../../shared/api/types'
import { formatInput } from '../../shared/lib/format'
import { parseDecimal } from '../../shared/lib/numbers'

/** Weights to try out, as typed. The others are those of the server. */
export type TriedWeights = Partial<Record<WeightName, string>>

interface WeightField {
  name: WeightName
  /** Where the server has its value. */
  key: keyof Weights
  label: string
  /** What a high weight puts first. */
  help: string
  /** The range of the slider, which covers the useful part. Anything above can be typed. */
  slider: { min: number; max: number; step: number }
}

const SHARE = { min: 0, max: 1, step: 0.05 }

/** The weights that can be tried, in the order of the formula. */
export const WEIGHTS: WeightField[] = [
  {
    name: 'text_weight',
    key: 'text',
    label: 'Khớp từ',
    help: 'Có nhiều từ của câu tìm hơn. Từ hiếm tính nhiều hơn.',
    slider: { ...SHARE, min: 0.05 },
  },
  {
    name: 'phrase_weight',
    key: 'phrase',
    label: 'Khớp cụm',
    help: 'Các từ liền nhau, đúng thứ tự và đúng dấu.',
    slider: SHARE,
  },
  {
    name: 'distance_weight',
    key: 'distance',
    label: 'Gần vị trí',
    help: 'Gần vị trí đã chọn hơn. Chỉ tính khi có vị trí.',
    slider: SHARE,
  },
  {
    name: 'region_weight',
    key: 'region',
    label: 'Đúng tỉnh',
    help: 'Nằm trong tỉnh đã chọn. Chỉ tính khi chọn tỉnh.',
    slider: SHARE,
  },
  {
    name: 'exact_weight',
    key: 'exact',
    label: 'Đúng tên',
    help: 'Câu tìm là cả cái tên.',
    slider: SHARE,
  },
  {
    name: 'half_distance_km',
    key: 'half_distance_km',
    label: 'Nửa điểm ở (km)',
    help: 'Cách vị trí chừng này thì “Gần vị trí” còn 0,50.',
    slider: { min: 1, max: 50, step: 1 },
  },
]

export type Signal = keyof Signals

/** The signals of the score, in the order of the formula. */
export const SIGNALS = WEIGHTS.filter(({ key }) => key !== 'half_distance_km') as (WeightField & { key: Signal })[]

/** The limits of ScoringWeights in the server. */
const MAX_WEIGHT = 1_000
const MAX_HALF_DISTANCE_KM = 100_000

/** Why the server would reject a typed weight, empty when it would not. */
export function weightProblem(name: WeightName, typed: string): string {
  const value = parseDecimal(typed)
  const max = name === 'half_distance_km' ? MAX_HALF_DISTANCE_KM : MAX_WEIGHT
  // Without any text or any distance there would be nothing to divide by.
  const aboveZero = name === 'half_distance_km' || name === 'text_weight'
  if (value === null) return 'Hãy nhập một số, ví dụ 0,4.'
  if (value < 0 || value > max || (aboveZero && value === 0)) {
    return `Hãy nhập số ${aboveZero ? 'lớn hơn 0,' : 'từ 0'} đến ${formatInput(max)}.`
  }
  return ''
}

/** The typed weights that the server accepts, as query parameters. */
export function weightParameters(tried: TriedWeights): Partial<Record<WeightName, string>> {
  return Object.fromEntries(
    WEIGHTS.flatMap(({ name }) => {
      const typed = tried[name]
      return typed === undefined || weightProblem(name, typed) ? [] : [[name, String(parseDecimal(typed))]]
    }),
  )
}

/** The lines for the settings file of the server that make the tried weights the usual ones. */
export function weightSettings(tried: TriedWeights): string {
  const parameters = weightParameters(tried)
  return WEIGHTS.filter(({ name }) => parameters[name] !== undefined)
    .map(({ name, key }) => `GEOSEARCH_WEIGHTS_${key.toUpperCase()}=${parameters[name]}`)
    .join('\n')
}

/** The value of a signal, null when it was not part of the score or an older server does not know it. */
export function signalOf(place: RankedPlace, signal: Signal): number | null {
  const signals: Partial<Signals> = place.signals ?? {}
  return signals[signal] ?? null
}

/** The formula with the numbers of one place. Signals without a value count in neither sum. */
export function explainScore(place: RankedPlace, weights: Weights) {
  const parts = SIGNALS.flatMap(({ key, label }) => {
    const value = signalOf(place, key)
    return value === null || !Number.isFinite(weights[key]) ? [] : [{ label, value, weight: weights[key] }]
  })
  return {
    parts,
    sum: parts.reduce((sum, { value, weight }) => sum + value * weight, 0),
    totalWeight: parts.reduce((sum, { weight }) => sum + weight, 0),
  }
}
