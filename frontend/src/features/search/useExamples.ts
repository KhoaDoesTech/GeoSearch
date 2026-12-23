import { useEffect, useState } from 'react'
import { autocomplete } from '../../shared/api/search'
import { EXAMPLE_OPTIONS, examplesFrom, SAMPLE_OPTIONS, SAMPLE_TEXTS, type Example } from './examples'

export type CountedExample = Example & { count: number }

/** The examples of the data that was asked last, so that coming back to the start page asks nothing. */
let known: { version: string; examples: CountedExample[] } | null = null

async function load(signal: AbortSignal): Promise<CountedExample[]> {
  for (const text of SAMPLE_TEXTS) {
    const { results } = await autocomplete(text, SAMPLE_OPTIONS, signal)
    if (results.length === 0) continue
    const counted = await Promise.all(
      examplesFrom(results).map(async (example) => {
        const { total } = await autocomplete(example.text, EXAMPLE_OPTIONS, signal)
        return { ...example, count: total.dataset }
      }),
    )
    return counted.filter(({ count }) => count > 0)
  }
  return []
}

/**
 * Example searches that find something in the user's own places, null until they are known.
 *
 * @param version changes with the data, null while there is none
 */
export function useExamples(version: string | null): CountedExample[] | null {
  const [examples, setExamples] = useState(known?.version === version ? known.examples : null)
  useEffect(() => {
    if (version === null || known?.version === version) return
    const controller = new AbortController()
    load(controller.signal).then(
      (loaded) => {
        known = { version, examples: loaded }
        setExamples(loaded)
      },
      () => !controller.signal.aborted && setExamples([]),
    )
    return () => controller.abort()
  }, [version])
  return examples
}
