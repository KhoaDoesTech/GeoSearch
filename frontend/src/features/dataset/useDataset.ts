import { useCallback, useEffect, useRef, useState } from 'react'
import {
  getDatasetStatus,
  removeAllPlaces,
  removePlace,
  saveRows,
  resumeFile,
  sendFile,
  syncDataset,
  type DatasetMode,
} from '../../shared/api/dataset'
import { hasCode, problemOf, type Problem } from '../../shared/api/errors'
import type { DatasetChange, DatasetStatus, Row } from '../../shared/api/types'
import { canLeaveWhileSending } from '../../shared/api/upload'
import {
  describeChange,
  describeCleared,
  describeResumedFailure,
  describeSaveFailure,
  describeUploadFailure,
  rejection,
} from './messages'

/** While the server has not read its files or database yet, the page asks for its state this often. */
const FIRST_SYNC_POLL_MS = 3_000
/** Slower while reading fails, which can last until someone fixes the source. */
const FAILED_SYNC_POLL_MS = 15_000
/** What fetch can send in a header. */
const KEY_FORMAT = /^[\x20-\x7e]+$/

/** What happened to the last change of the data, until it is dismissed. */
export interface DatasetNotice extends Problem {
  /** Tells notices with the same text apart, so that each is shown afresh. */
  id: number
  state: 'pending' | 'done' | 'failed'
  /** The counts, when the change was more than one place. */
  change?: DatasetChange
  /** What to do about the rows that were skipped. */
  advice?: string
  /** The answers to a question. */
  actions?: { label: string; danger?: boolean; run: () => void }[]
  /** Set when the server needs its key: runs the same change again with it. */
  retry?: (key: string) => void
}

type NewNotice = Omit<DatasetNotice, 'id'>

interface Change {
  pending: string
  send: (key: string) => Promise<DatasetChange>
  done: (result: DatasetChange) => Omit<NewNotice, 'state'>
  failed: (cause: unknown) => Omit<NewNotice, 'state'>
  onDone?: () => void
  /** Whether it was sent by a page that was closed since, so that it cannot be sent again. */
  isResumed?: boolean
}

const FIX_ROWS = 'Sửa các dòng này trong file rồi nạp lại bằng “Thêm và cập nhật”.'
const withCounts = (advice: string) => (change: DatasetChange) => ({ message: describeChange(change), change, advice })

/** The user's own data on the server: its state, and every way to change it. */
export function useDataset(onChanged: () => void) {
  const [status, setStatus] = useState<DatasetStatus | null>(null)
  /** Whether the server did not answer the last time. */
  const [offline, setOffline] = useState(false)
  const [changing, setChanging] = useState(false)
  const [notice, setNotice] = useState<DatasetNotice | null>(null)
  /** The file that was chosen or dropped, until it is sent. */
  const [file, setFile] = useState<File | null>(null)
  const [mode, setMode] = useState<DatasetMode>('merge')
  const noticeId = useRef(0)
  /** The key that worked, kept for this visit only, so that it is asked for once. */
  const key = useRef('')
  /** Counts the start and the end of each change, so that a status asked for before or during one is not shown. */
  const changes = useRef(0)
  const busy = useRef(false)
  const replacing = mode === 'replace' && status?.places !== 0
  const maxBytes = typeof status?.max_file_size === 'number' ? status.max_file_size : Infinity

  const show = useCallback((next: NewNotice) => setNotice({ ...next, id: ++noticeId.current }), [])

  const refresh = useCallback((signal?: AbortSignal) => {
    const before = changes.current
    getDatasetStatus(signal).then(
      (next) => {
        setOffline(false)
        if (before === changes.current) setStatus(next)
      },
      (cause: unknown) => {
        if (signal?.aborted) return
        // What was known stays on the page, the message about the connection says that it may be old.
        setOffline(hasCode(cause, 'NETWORK_ERROR', 'SERVER_UNAVAILABLE', 'TIMEOUT'))
      },
    )
  }, [])

  // Asks again when the user comes back to the page, because a sync or a restart of the server changes the data.
  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    refresh(signal)
    window.addEventListener('focus', () => refresh(signal), { signal })
    return () => controller.abort()
  }, [refresh])

  // Until the data was read once, and while the server does not answer.
  let pollMs = 0
  if (offline || status === null || (status.sync_error && status.synced_at === null)) pollMs = FAILED_SYNC_POLL_MS
  else if (status.has_source && status.synced_at === null) pollMs = FIRST_SYNC_POLL_MS
  useEffect(() => {
    if (!pollMs) return
    const controller = new AbortController()
    const timer = setInterval(() => refresh(controller.signal), pollMs)
    return () => {
      clearInterval(timer)
      controller.abort()
    }
  }, [pollMs, refresh])

  /** @param typedKey the key that the user just typed, otherwise the one that worked before is sent */
  const run = useCallback(
    async function run(change: Change, typedKey?: string) {
      if (busy.current) return
      const sentKey = typedKey?.trim() ?? key.current
      const retry = (next: string) => void run(change, next)
      if (sentKey && !KEY_FORMAT.test(sentKey)) {
        return show({ state: 'failed', message: 'Khoá chỉ gồm chữ không dấu, số và ký hiệu.', retry })
      }
      busy.current = true
      changes.current++
      setChanging(true)
      show({ state: 'pending', message: change.pending })
      try {
        const result = await change.send(sentKey)
        key.current = sentKey
        show({ state: 'done', ...change.done(result) })
        change.onDone?.()
        onChanged()
      } catch (cause) {
        if (hasCode(cause, 'UNAUTHORIZED') && !change.isResumed) {
          key.current = ''
          show({ state: 'failed', ...problemOf(cause), detail: undefined, retry })
        } else {
          // The key was not refused.
          key.current = sentKey
          show({ state: 'failed', ...change.failed(cause) })
        }
      } finally {
        changes.current++
        busy.current = false
        setChanging(false)
        refresh()
      }
    },
    [onChanged, refresh, show],
  )

  // A file that was being sent when the page was closed.
  const resumed = useRef(false)
  useEffect(() => {
    if (resumed.current) return
    resumed.current = true
    void resumeFile().then(
      (sent) =>
        sent &&
        run({
          pending: `Đang nạp ${sent.file.name}…`,
          send: () => sent.change,
          done: withCounts(FIX_ROWS),
          failed: (cause) => describeResumedFailure(cause, sent.file),
          isResumed: true,
        }),
    )
  }, [run])

  /** Keeps a file to be sent, unless the server would refuse it anyway. */
  const chooseFile = useCallback(
    (chosen: File | null) => {
      const reason = chosen && rejection(chosen, maxBytes)
      setFile(reason ? null : chosen)
      if (reason) show({ state: 'failed', message: reason })
      else setNotice(null)
      return !reason
    },
    [maxBytes, show],
  )

  const upload = useCallback(
    (sent: File, mode: DatasetMode, deleteMissing = false) =>
      void run({
        pending: `Đang nạp ${sent.name}…${canLeaveWhileSending ? ' Bạn có thể đóng trang này.' : ''}`,
        send: (sentKey) => sendFile(sent, mode, deleteMissing, sentKey),
        done: withCounts(FIX_ROWS),
        onDone: () => setFile(null),
        failed: (cause) => {
          // The browser would send neither this file nor a corrected one again, so it has to be chosen once more.
          if (hasCode(cause, 'INVALID_FILE', 'INVALID_DATA', 'INVALID_REQUEST', 'FILE_CHANGED')) setFile(null)
          if (!hasCode(cause, 'DELETIONS_NOT_CONFIRMED')) return describeUploadFailure(cause, sent, maxBytes)
          return {
            ...problemOf(cause),
            actions: [
              { label: 'Xoá và thay', danger: true, run: () => upload(sent, 'replace', true) },
              { label: 'Chỉ thêm và cập nhật', run: () => upload(sent, 'merge') },
            ],
          }
        },
      }),
    [maxBytes, run],
  )

  /** Loads a file at once. Only one that deletes places waits until the user has confirmed it. */
  const receive = useCallback(
    (chosen: File) => {
      if (chooseFile(chosen) && !replacing) upload(chosen, mode)
    },
    [chooseFile, mode, replacing, upload],
  )

  const sync = useCallback(
    () =>
      void run({
        pending: 'Đang đọc lại dữ liệu…',
        send: syncDataset,
        done: withCounts('Sửa các dòng này trên máy chủ, trong file hoặc database, rồi bấm Đọc lại dữ liệu.'),
        failed: problemOf,
      }),
    [run],
  )

  /** @param rows all rows of the place, because they replace those that are there */
  const save = useCallback(
    (rows: Row[], name: string, onDone: () => void) =>
      void run({
        pending: 'Đang lưu…',
        send: (sentKey) => saveRows(rows, sentKey),
        done: ({ added, replaced }) => ({
          message: added ? `Đã thêm ${name}.` : replaced ? `Đã lưu ${name}.` : `${name} không có gì thay đổi.`,
        }),
        failed: describeSaveFailure,
        onDone,
      }),
    [run],
  )

  const remove = useCallback(
    (id: string, name: string) =>
      void run({
        pending: `Đang xoá ${name}…`,
        send: (sentKey) => removePlace(id, sentKey),
        done: ({ removed }) => ({ message: removed ? `Đã xoá ${name}.` : `${name} đã được xoá từ trước.` }),
        failed: problemOf,
      }),
    [run],
  )

  const clear = useCallback(
    () =>
      void run({
        pending: 'Đang xoá hết dữ liệu…',
        send: removeAllPlaces,
        done: (change) => ({ message: describeCleared(change) }),
        failed: problemOf,
      }),
    [run],
  )

  const dismiss = useCallback(() => setNotice(null), [])
  /** Takes away what is no longer news. A change that still runs stays visible. */
  const dismissOld = useCallback(() => setNotice((current) => (current?.state === 'pending' ? current : null)), [])

  return {
    status,
    offline,
    maxBytes,
    changing,
    notice,
    file,
    mode,
    setMode,
    replacing,
    chooseFile,
    receive,
    upload,
    sync,
    save,
    remove,
    clear,
    dismiss,
    dismissOld,
  }
}

export type Dataset = ReturnType<typeof useDataset>
