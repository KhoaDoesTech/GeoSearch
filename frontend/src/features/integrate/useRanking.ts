import { useEffect, useMemo, useState } from 'react'
import { problemOf, type Problem } from '../../shared/api/errors'
import { getWeights, searchRanked, type SearchOptions } from '../../shared/api/search'
import type { RankedResponse, Weights } from '../../shared/api/types'
import { keyOf } from '../../shared/lib/place'
import { weightParameters, type TriedWeights } from './weights'

/** After the last change of a weight. The answers of VietMap are kept by the server, so trying uses no quota. */
const DELAY_MS = 400

/** The weights of the server, null until they are known. */
export function useDefaultWeights(): Weights | null {
  const [weights, setWeights] = useState<Weights | null>(null)
  useEffect(() => {
    const controller = new AbortController()
    // Without them the fields stay empty. The search shows why the server cannot be reached.
    getWeights(controller.signal).then(setWeights, () => {})
    return () => controller.abort()
  }, [])
  return weights
}

interface Ranking {
  /** Of the search without the weights, which tells what the order can be compared with. */
  search: string
  response: RankedResponse
}

/** The results of a search ranked with the tried weights, and the places they have with the usual ones. */
export function useRanking(text: string, options: SearchOptions, tried: TriedWeights) {
  const [ranking, setRanking] = useState<Ranking | null>(null)
  const [usual, setUsual] = useState<Ranking | null>(null)
  const [error, setError] = useState<Problem | null>(null)
  const search = JSON.stringify([text, options])
  // As text, so that typing something that is not a number yet does not search again.
  const weights = JSON.stringify(weightParameters(tried))

  useEffect(() => {
    if (!text) return
    const controller = new AbortController()
    const timer = setTimeout(async () => {
      try {
        const response = await searchRanked(text, options, JSON.parse(weights), controller.signal)
        setError(null)
        setRanking({ search, response })
        if (weights === '{}') return setUsual({ search, response })
        // After the first answer, when the server has that of VietMap already.
        if (usual?.search !== search) {
          setUsual({ search, response: await searchRanked(text, options, {}, controller.signal) })
        }
      } catch (cause) {
        if (!controller.signal.aborted) setError(problemOf(cause))
      }
    }, weights === '{}' ? 0 : DELAY_MS)
    return () => {
      clearTimeout(timer)
      controller.abort()
    }
    // The options are part of the search, and the usual order is only needed once for it.
  }, [search, weights])

  const usualPlaces = useMemo(
    () => (usual?.search === search ? usual.response.results.map(keyOf) : []),
    [usual, search],
  )
  return { response: ranking?.search === search ? ranking.response : null, usualPlaces, error }
}
