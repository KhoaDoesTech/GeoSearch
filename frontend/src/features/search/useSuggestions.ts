import { useCallback, useEffect, useState } from 'react'
import { autocomplete, type SearchOptions } from '../../shared/api/search'
import type { Place } from '../../shared/api/types'
import { keyOf } from '../../shared/lib/place'

/** About the time between two keystrokes, because every new text that reaches VietMap uses up quota. */
const DELAY_MS = 250
const MAX_SUGGESTIONS = 8
const NONE = { text: '', items: [] as Place[], active: -1 }

/**
 * Suggestions for what is being typed. The previous ones stay until the new ones arrive, so that the list does not
 * flicker. The suggestion that the user is on stays chosen when the new list has it too.
 *
 * @param typed what to suggest for, empty for nothing
 */
export function useSuggestions(typed: string, options: SearchOptions) {
  const [suggestions, setSuggestions] = useState(NONE)

  useEffect(() => {
    if (!typed.trim()) {
      setSuggestions(NONE)
      return
    }
    const controller = new AbortController()
    const timer = setTimeout(async () => {
      // Errors are reported when the user submits the search.
      const items = await autocomplete(typed, { ...options, limit: MAX_SUGGESTIONS }, controller.signal)
        .then((response) => response.results)
        .catch((): Place[] => [])
      if (controller.signal.aborted) return
      setSuggestions((current) => {
        const chosen = current.items[current.active]
        const active = chosen ? items.findIndex((place) => keyOf(place) === keyOf(chosen)) : -1
        return { text: typed, items, active }
      })
    }, DELAY_MS)
    return () => {
      clearTimeout(timer)
      controller.abort()
    }
  }, [typed, options])

  const setActive = useCallback((active: number) => setSuggestions((current) => ({ ...current, active })), [])

  return { ...suggestions, waiting: typed.trim() !== '' && suggestions.text !== typed, setActive }
}
