import { useSyncExternalStore } from 'react'
import type { IconName } from '../shared/ui/Icon'

export type Area = 'tim-kiem' | 'du-lieu' | 'tich-hop'

/** The areas of the page by the start of their address, the first one is where the page opens. */
export const AREAS: { area: Area; label: string; icon: IconName }[] = [
  { area: 'tim-kiem', label: 'Tìm kiếm', icon: 'search' },
  { area: 'du-lieu', label: 'Dữ liệu', icon: 'database' },
  { area: 'tich-hop', label: 'Tích hợp', icon: 'code' },
]

/** The details of a result, which cover the list on a phone. */
export const DETAIL_VIEW = 'chi-tiet'

export interface Route {
  area: Area
  /** What is shown inside the area, empty for its start. */
  view: string
}

/** Reads the part of the address behind "#". Anything unknown is the first area. */
export function parseRoute(hash: string): Route {
  const [start, view = ''] = hash.replace(/^#\/?/, '').split('/')
  const known = AREAS.find(({ area }) => area === start)
  return known ? { area: known.area, view } : { area: AREAS[0].area, view: '' }
}

function subscribe(onChange: () => void) {
  window.addEventListener('hashchange', onChange)
  return () => window.removeEventListener('hashchange', onChange)
}

/** The part of the page that its address asks for. */
export function useRoute(): Route {
  return parseRoute(useSyncExternalStore(subscribe, () => location.hash))
}
