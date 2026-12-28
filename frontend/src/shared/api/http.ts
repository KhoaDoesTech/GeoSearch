import { API, serverUrl } from './config'
import { ApiError, errorCodeOf, type Facts } from './errors'

export const KEY_HEADER = 'X-API-Key'

/** A server that does not answer must not keep the page waiting. */
export const STATUS_TIMEOUT_MS = 10_000

type Json = Record<string, unknown>

export const isObject = (value: unknown): value is Json =>
  typeof value === 'object' && value !== null && !Array.isArray(value)
export const areNumbers = (body: Json, ...names: string[]) => names.every((name) => typeof body[name] === 'number')

function textIn(body: Json | null, name: string): string | undefined {
  const value = body?.[name]
  return typeof value === 'string' ? value : undefined
}

function errorOf(parsed: unknown, { status, headers }: Response, keySent: boolean): ApiError {
  const body = isObject(parsed) ? parsed : null
  // The server puts a request id on every response, a proxy that answers for a server that is down does not.
  const requestId = textIn(body, 'request_id') ?? headers.get('X-Request-Id') ?? undefined
  const facts: Facts = {
    status,
    parameter: textIn(body, 'parameter'),
    requestId,
    retryAfter: headers.get('Retry-After') ?? undefined,
    keySent,
  }
  return new ApiError(errorCodeOf(textIn(body, 'code'), status, requestId !== undefined), facts, textIn(body, 'detail'))
}

/**
 * @param path below the version of the API
 * @param timeoutMs null to wait as long as it takes
 * @param isValid whether a successful body has the shape that the page reads, which an older server may not have
 * @param send how the request is made, if not by the page itself
 * @throws ApiError, or the cause when the caller aborted the request
 */
export async function fetchJson<T>(
  path: string,
  init: RequestInit,
  timeoutMs: number | null,
  isValid: (body: unknown) => boolean,
  send: (url: string, init: RequestInit) => Promise<Response> = fetch,
): Promise<T> {
  const deadline = timeoutMs === null ? null : AbortSignal.timeout(timeoutMs)
  const signal = AbortSignal.any([init.signal, deadline].filter((each) => each != null))
  let response: Response
  let parsed: unknown
  try {
    response = await send(serverUrl(`${API}${path}`), { ...init, signal })
    // A body that is not JSON is told apart below, one cut off by an abort is not.
    parsed = await response.json().catch((cause: unknown) => {
      if (signal.aborted) throw cause
      return null
    })
  } catch (cause) {
    if (init.signal?.aborted) throw cause
    throw new ApiError(deadline?.aborted ? 'TIMEOUT' : 'NETWORK_ERROR', { status: 0 })
  }
  if (!response.ok) throw errorOf(parsed, response, new Headers(init.headers).has(KEY_HEADER))
  if (!isValid(parsed)) throw new ApiError('INVALID_RESPONSE', { status: response.status })
  return parsed as T
}
