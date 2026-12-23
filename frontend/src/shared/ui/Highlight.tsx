import type { Highlighter } from '../lib/text'

interface Props {
  text: string
  /** All texts of the place, of which this is one. */
  whole: string
  highlighter: Highlighter
}

export function Highlight({ text, whole, highlighter }: Props) {
  return highlighter(text, whole).map(({ part, marked }, i) => (marked ? <mark key={i}>{part}</mark> : part))
}
