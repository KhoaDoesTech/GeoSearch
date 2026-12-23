import { useCallback, useEffect, useState } from 'react'
import { problemOf, type Problem } from '../../shared/api/errors'
import { autocomplete, type SearchOptions } from '../../shared/api/search'
import type { Place, PlaceResponse } from '../../shared/api/types'
import { samePlace } from '../../shared/lib/place'
import { DEFAULT_OPTIONS } from './options'

interface SearchRequest {
  text: string
  options: SearchOptions
}

export interface Shown {
  response: PlaceResponse
  /** Kept with their response, so that the list is never labelled with a choice it was not ranked with. */
  options: SearchOptions
}

/**
 * The search of the page: what is asked for, its results and which of them is chosen. Every new request cancels the one
 * before, so late answers cannot replace newer ones.
 */
export function useSearch() {
  const [form, setForm] = useState<{ options: SearchOptions; request: SearchRequest | null }>({
    options: DEFAULT_OPTIONS,
    request: null,
  })
  const [shown, setShown] = useState<Shown | null>(null)
  const [error, setError] = useState<Problem | null>(null)
  const [loading, setLoading] = useState(false)
  const [chosen, setChosen] = useState<Place | null>(null)
  const { options, request } = form

  /** @param place the suggestion that was chosen, selected as soon as the list has it */
  const submit = useCallback((typed: string, place?: Place) => {
    const text = typed.trim()
    if (!text) return
    setForm((current) => ({ ...current, request: { text, options: current.options } }))
    setChosen(place ?? null)
  }, [])

  /** Changes options and, when there was a search, searches again with them. */
  const choose = useCallback((changed: Partial<SearchOptions>) => {
    setForm(({ options, request }) => {
      const next = { ...options, ...changed }
      return { options: next, request: request && { ...request, options: next } }
    })
  }, [])

  /** Runs the last search once more, for example after an error or new data. */
  const repeat = useCallback(() => choose({}), [choose])

  useEffect(() => {
    if (!request) return
    const { text, options } = request
    const controller = new AbortController()
    const { signal } = controller
    setLoading(true)
    setError(null)
    autocomplete(text, options, signal)
      .then(
        (response) => {
          if (!signal.aborted) setShown({ response, options })
        },
        (cause: unknown) => {
          if (signal.aborted) return
          // The list of the same text stays below the error. One of another text would answer another question.
          setShown((current) => (current?.response.query === text ? current : null))
          setError(problemOf(cause))
        },
      )
      .finally(() => {
        if (!signal.aborted) setLoading(false)
      })
    return () => controller.abort()
  }, [request])

  /** Back to the start, as the page opens. */
  const reset = useCallback(() => {
    setForm({ options: DEFAULT_OPTIONS, request: null })
    setShown(null)
    setError(null)
    setLoading(false)
    setChosen(null)
  }, [])

  const picked = shown && chosen ? samePlace(shown.response.results, chosen) : undefined

  return { options, text: request?.text ?? '', shown, error, loading, picked, submit, choose, repeat, reset, setChosen }
}

export type Search = ReturnType<typeof useSearch>
