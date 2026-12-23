import { useEffect, useState } from 'react'
import { fetchJson, isObject, STATUS_TIMEOUT_MS } from './http'
import type { ServerInfo } from './types'

/**
 * How the server is set up: null until it is known, empty when the server does not tell. Asked again when the user comes
 * back to the page, because a restart can change it.
 */
export function useServerInfo(): Partial<ServerInfo> | null {
  const [info, setInfo] = useState<Partial<ServerInfo> | null>(null)
  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    const refresh = () =>
      void getInfo(signal).then(setInfo, () => !signal.aborted && setInfo((current) => current ?? {}))
    refresh()
    window.addEventListener('focus', refresh, { signal })
    return () => controller.abort()
  }, [])
  return info
}

const getInfo = (signal: AbortSignal) =>
  fetchJson<ServerInfo>(
    '/info',
    { signal },
    STATUS_TIMEOUT_MS,
    (body) => isObject(body) && typeof body.vietmap_enabled === 'boolean',
  )
