import type { SearchOptions } from '../../shared/api/search'
import type { Place } from '../../shared/api/types'
import { fold } from '../../shared/lib/text'
import { DEFAULT_OPTIONS } from './options'

/** An example of a way to search, made from the user's own places. */
export interface Example {
  /** What it shows. */
  way: string
  text: string
}

/** Only the user's own places are asked for examples, so they cost nothing at VietMap. */
export const EXAMPLE_OPTIONS: SearchOptions = { ...DEFAULT_OPTIONS, source: 'dataset', limit: 1 }

/** Nearly every Vietnamese place has a word with the first of these, the others are for data of another kind. */
export const SAMPLE_TEXTS = ['n', 'a', '1']
export const SAMPLE_OPTIONS: SearchOptions = { ...EXAMPLE_OPTIONS, limit: 50 }

const PROVINCE = 0

const words = (text: string) => text.toLowerCase().split(/\s+/).filter(Boolean)
const startOf = (name: string, length: number) => words(name).slice(0, length).join(' ')

/** The first words that most names share, such as the kind of the place. Longer ones win when they are as frequent. */
function commonStart(places: Place[]): string {
  const counts = new Map<string, number>()
  for (const { name } of places) {
    for (const length of [2, 3]) {
      if (words(name).length > length) {
        const start = startOf(name, length)
        counts.set(start, (counts.get(start) ?? 0) + 1)
      }
    }
  }
  const [best] = [...counts].sort(([a, countA], [b, countB]) => countB - countA || b.length - a.length)
  return best?.[0] ?? startOf(places[0]?.name ?? '', 2)
}

/** Examples of the ways to search that these places allow. */
export function examplesFrom(places: Place[]): Example[] {
  const start = commonStart(places)
  if (!start) return []
  const examples: Example[] = [{ way: fold(start) === start ? 'Theo tên' : 'Gõ không dấu', text: fold(start) }]
  const street = places.map(({ address }) => address.split(',')[0].trim()).find((part) => /^\d+\S*\s+\p{L}/u.test(part))
  if (street) examples.push({ way: 'Số nhà, tên đường', text: street })
  const province = places
    .filter(({ name }) => name.toLowerCase().startsWith(start))
    .flatMap(({ boundaries }) => boundaries)
    .find(({ type }) => type === PROVINCE)
  if (province) examples.push({ way: 'Tên kèm tỉnh, thành', text: `${start} ${province.name.toLowerCase()}` })
  return examples
}
