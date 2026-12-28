import { useEffect, useState } from 'react'
import { getRows } from '../../shared/api/dataset'
import type { Place } from '../../shared/api/types'
import { otherColumns, ownIdOf, rowOfPlace } from '../../shared/lib/place'

const NONE: [column: string, value: string][] = []

/** The other columns of one of the user's own places, which a search does not return. Empty until they are read. */
export function useOtherColumns(place: Place) {
  const [read, setRead] = useState({ place, columns: NONE, failed: false })
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    const id = ownIdOf(place)
    if (id === null) return
    let stale = false
    getRows(id).then(
      (rows) => !stale && setRead({ place, columns: otherColumns(rowOfPlace(rows, place) ?? {}, place), failed: false }),
      () => !stale && setRead({ place, columns: NONE, failed: true }),
    )
    return () => {
      stale = true
    }
  }, [place, attempt])
  const retry = () => {
    setRead({ place, columns: NONE, failed: false })
    setAttempt(attempt + 1)
  }
  return { ...(read.place === place ? read : { columns: NONE, failed: false }), retry }
}
