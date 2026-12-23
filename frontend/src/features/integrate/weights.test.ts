import { describe, expect, it } from 'vitest'
import type { RankedPlace } from '../../shared/api/types'
import { placeOf } from '../../shared/testing/place'
import { explainScore, weightParameters, weightProblem, weightSettings } from './weights'

describe('weightProblem', () => {
  it.each([
    ['text_weight', '0,4'],
    ['phrase_weight', '0'],
    ['half_distance_km', '100000'],
  ] as const)('%s can be %s', (name, typed) => expect(weightProblem(name, typed)).toBe(''))

  it.each([
    ['text_weight', '0'],
    ['phrase_weight', '-1'],
    ['exact_weight', '1001'],
    ['half_distance_km', ''],
  ] as const)('%s cannot be "%s"', (name, typed) => expect(weightProblem(name, typed)).not.toBe(''))
})

it('sends and saves only the weights that the server accepts', () => {
  const tried = { text_weight: '0,5', phrase_weight: 'abc', half_distance_km: '5' }
  expect(weightParameters(tried)).toEqual({ text_weight: '0.5', half_distance_km: '5' })
  expect(weightSettings(tried)).toBe('GEOSEARCH_WEIGHTS_TEXT=0.5\nGEOSEARCH_WEIGHTS_HALF_DISTANCE_KM=5')
})

it('explains a score without the signals that did not count', () => {
  const place: RankedPlace = {
    ...placeOf({}),
    score: 0.8,
    match: 'name',
    signals: { text: 1, phrase: 0.5, distance: null, region: null, exact: null },
  }
  const { parts, sum, totalWeight } = explainScore(place, {
    text: 0.6,
    phrase: 0.4,
    distance: 0.5,
    region: 0.2,
    exact: 0.2,
    half_distance_km: 10,
  })
  expect(parts.map(({ label }) => label)).toEqual(['Khớp từ', 'Khớp cụm'])
  expect(sum / totalWeight).toBeCloseTo(0.8)
})
