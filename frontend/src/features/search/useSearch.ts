import { useCallback, useEffect, useRef, useState } from 'react'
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
  /** What is in the search field. Not a state, so that typing does not redraw the results. */
  const typed = useRef('')
  const type = useCallback((text: string) => {
    typed.current = text
  }, [])

  /** @param place the suggestion that was chosen, selected as soon as the list has it */
  const submit = useCallback((entered: string, place?: Place) => {
    const text = entered.trim()
    if (!text) return
    typed.current = text
    setForm((current) => ({ ...current, request: { text, options: current.options } }))
    setChosen(place ?? null)
  }, [])

  /** Changes how the list that is shown is searched for, whatever was typed since. */
  const refine = useCallback((changed: Partial<SearchOptions>, text = '') => {
    setForm(({ options, request }) => {
      const next = { ...options, ...changed }
      return { options: next, request: request && { text: text || request.text, options: next } }
    })
  }, [])

  /** Chooses a filter. When there was a search, it searches again for what the search field shows now. */
  const choose = useCallback(
    (changed: Partial<SearchOptions>) => refine(changed, typed.current.trim()),
    [refine],
  )

  /** Runs the last search once more, for example after an error or new data. */
  const repeat = useCallback(() => refine({}), [refine])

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
    typed.current = ''
    setForm({ options: DEFAULT_OPTIONS, request: null })
    setShown(null)
    setError(null)
    setLoading(false)
    setChosen(null)
  }, [])

  const picked = shown && chosen ? samePlace(shown.response.results, chosen) : undefined

  return { options, text: request?.text ?? '', shown, error, loading, picked, type, submit, choose, refine, repeat, reset, setChosen }
}

export type Search = ReturnType<typeof useSearch>
