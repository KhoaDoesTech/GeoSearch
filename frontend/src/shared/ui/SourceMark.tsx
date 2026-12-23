import type { Source } from '../api/types'
import { formatNumber } from '../lib/format'
import { SOURCE_LABELS } from '../lib/place'

/** The pin of a source: filled for the user's own places, an outline for VietMap, so that colour is not needed. */
export function SourcePin({ source }: { source: Source }) {
  return (
    <svg className={`pin ${source}`} viewBox="0 0 20 24" aria-hidden="true">
      <path d="M10 1.5a7.5 7.5 0 0 0-7.5 7.5c0 5.4 7.5 13 7.5 13s7.5-7.6 7.5-13A7.5 7.5 0 0 0 10 1.5Z" />
      <circle cx="10" cy="9" r="2.6" />
    </svg>
  )
}

/** The pin with the name of the source, and how many places are from it. */
export function SourceMark({ source, count }: { source: Source; count?: number }) {
  return (
    <span className={`source ${source}`}>
      <SourcePin source={source} />
      {count !== undefined && `${formatNumber(count)} `}
      {SOURCE_LABELS[source]}
    </span>
  )
}
