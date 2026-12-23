import { ApiError, hasCode } from './errors'
import { areNumbers, fetchJson, isObject, KEY_HEADER, STATUS_TIMEOUT_MS } from './http'
import type { DatasetChange, DatasetStatus, Row } from './types'

/** A large file on a slow network, or a large database, takes a while. */
export const CHANGE_TIMEOUT_MS = 5 * 60_000

/** What a file does to the data: replace all of it, or add its rows and replace those with the same Id. */
export type DatasetMode = 'replace' | 'merge'

export function getDatasetStatus(signal?: AbortSignal) {
  return fetchJson<DatasetStatus>(
    '/dataset',
    { signal },
    STATUS_TIMEOUT_MS,
    (body) => isObject(body) && areNumbers(body, 'places') && Array.isArray(body.files),
  )
}

/** @param key only needed when the server requires one */
function change(path: string, method: string, key: string, body?: BodyInit) {
  const headers: Record<string, string> = {
    ...(key && { [KEY_HEADER]: key }),
    ...(typeof body === 'string' && { 'Content-Type': 'application/json' }),
  }
  return fetchJson<DatasetChange>(
    path,
    { method, body, headers },
    CHANGE_TIMEOUT_MS,
    (answer) =>
      isObject(answer) &&
      areNumbers(answer, 'places', 'added', 'replaced', 'removed', 'skipped') &&
      Array.isArray(answer.skipped_rows),
  )
}

/**
 * Changes the data with the rows of a file.
 *
 * @param deleteMissing whether replacing may delete places of the database that the file does not have
 */
export async function sendFile(file: File, mode: DatasetMode, deleteMissing: boolean, key: string) {
  const body = new FormData()
  body.append('file', file)
  try {
    return mode === 'replace'
      ? await change(`/dataset?delete_missing=${deleteMissing}`, 'PUT', key, body)
      : await change('/dataset/places', 'POST', key, body)
  } catch (cause) {
    // A browser does not send a file that was changed after it was chosen, and says the same as without a network.
    if (hasCode(cause, 'NETWORK_ERROR') && !(await isReadable(file))) throw new ApiError('FILE_CHANGED', { status: 0 })
    throw cause
  }
}

const isReadable = (file: File) =>
  file.slice(0, 1).arrayBuffer().then(
    () => true,
    () => false,
  )

/** All rows of one place, one for each of its names. The id is a parameter, because a path cannot hold every one. */
export function getRows(id: string) {
  return fetchJson<Row[]>(`/dataset/places?${new URLSearchParams({ id })}`, {}, STATUS_TIMEOUT_MS, Array.isArray)
}

/** Adds places, or replaces those with the same Id. */
export const saveRows = (rows: Row[], key: string) => change('/dataset/places', 'POST', key, JSON.stringify(rows))

export const removePlace = (id: string, key: string) =>
  change(`/dataset/places?${new URLSearchParams({ id })}`, 'DELETE', key)

/** Removes every place that the server keeps. The caller has asked the user before. */
export const removeAllPlaces = (key: string) => change('/dataset?confirm=true', 'DELETE', key)

/** Makes the server read its import folder and database again. */
export const syncDataset = (key: string) => change('/dataset/sync', 'POST', key)

/** Whether the places that were saved on the server cannot be read, from the reason in its status. */
export const isDamaged = (reason: string | null) => /saved places are damaged/.test(reason ?? '')
