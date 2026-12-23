import { useCallback, useSyncExternalStore } from 'react'

/** Where the page has one column, the width at which the style sheets change the layout. */
export const PHONE = '(max-width: 819px)'

export function useMediaQuery(query: string): boolean {
  const subscribe = useCallback(
    (onChange: () => void) => {
      const media = matchMedia(query)
      media.addEventListener('change', onChange)
      return () => media.removeEventListener('change', onChange)
    },
    [query],
  )
  return useSyncExternalStore(subscribe, () => matchMedia(query).matches)
}
