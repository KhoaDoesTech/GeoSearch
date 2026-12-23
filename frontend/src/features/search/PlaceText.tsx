import type { ReactNode } from 'react'
import type { Place } from '../../shared/api/types'
import { titleOf } from '../../shared/lib/place'
import type { Highlighter } from '../../shared/lib/text'
import { Highlight } from '../../shared/ui/Highlight'

interface Props {
  place: Place
  highlighter: Highlighter
  children?: ReactNode
}

/** The name and the address of a place, with what was searched for marked. */
export function PlaceText({ place, highlighter, children }: Props) {
  return (
    <span className="place-text">
      <strong>
        <Highlight text={titleOf(place)} whole={place.display} highlighter={highlighter} />
      </strong>
      {place.name && place.address && (
        <span>
          <Highlight text={place.address} whole={place.display} highlighter={highlighter} />
        </span>
      )}
      {children}
    </span>
  )
}
