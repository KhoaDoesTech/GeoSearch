import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import code from '../../../public/upload-worker.js?raw'
import { canLeaveWhileSending, CHECK_WORKER_MS, findUpload, RETRY_AFTER_MS, sendInBackground } from './upload'

type Listener = (event: unknown) => void

/** What the browser does between two events, which the pretended timers do not stop. */
const realTimeout = globalThis.setTimeout
const nextTask = () => new Promise((resolve) => realTimeout(resolve))

const URL_ = 'https://example.com/api'
const ANSWER = '{"places":2}'
const file = new File(['a'], 'kho.csv')
const upload = { task: 'send', url: URL_, method: 'POST', headers: { 'X-API-Key': 'k' }, file, waits: RETRY_AFTER_MS }
const FOLLOW = { task: 'follow' }

const answered = (status = 200) => new Response(ANSWER, { status, headers: { 'X-Request-Id': 'r' } })
const ofAProxy = () => new Response('Bad Gateway', { status: 502 })
const notReached = () => Promise.reject(new TypeError())

/** A file that was changed on the disk after it was chosen. */
function changedFile(): File {
  const changed = new File(['a'], 'kho.csv')
  const failing = () => new ReadableStream<never>({ start: (stream) => stream.error(new DOMException()) })
  changed.stream = failing
  changed.slice = () => ({ arrayBuffer: () => new Response(failing()).arrayBuffer() }) as unknown as Blob
  return changed
}

/** Reads a file through its stream, as a browser does. */
class StreamedResponse extends Response {
  constructor(body?: BodyInit | null, init?: ResponseInit) {
    super(body instanceof File ? body.stream() : body, init)
  }
}

/** public/upload-worker.js in a browser with these open pages. What it keeps outlives it. */
function startWorker(open: Set<string>, request: typeof fetch, stored = new Map<string, Response>()) {
  const caches = {
    open: async () => ({
      put: async (key: string, value: Response) => void stored.set(key, value),
      delete: async (key: string) => stored.delete(key),
    }),
    match: async (key: string) => stored.get(key),
  }
  let listener: Listener = () => {}
  const self = {
    addEventListener: (_: string, added: Listener) => (listener = added),
    clients: { get: async (id: string) => (open.has(id) ? { id } : undefined) },
  }
  new Function('self', 'caches', 'fetch', 'Response', code)(self, caches, request, StreamedResponse)

  return (data: unknown, page: string) => {
    const answers: unknown[] = []
    let done: Promise<unknown> = Promise.resolve()
    const port = { postMessage: (answer: unknown) => answers.push(answer) }
    listener({ data, source: { id: page }, ports: [port], waitUntil: (work: Promise<unknown>) => (done = work) })
    return { answers, done: () => done }
  }
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'setInterval', 'clearInterval'] })
})
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('the worker that sends files', () => {
  let answerNow: (response: Response) => void
  let request: ReturnType<typeof vi.fn<typeof fetch>>

  beforeEach(() => {
    const answer = new Promise<Response>((resolve) => (answerNow = resolve))
    request = vi.fn<typeof fetch>(() => answer)
  })

  it('sends the file and tells the page', async () => {
    const ask = startWorker(new Set(['one']), request)
    const sent = ask(upload, 'one')
    answerNow(answered())
    await sent.done()

    const init = request.mock.calls[0][1]
    expect(init).toMatchObject({ method: 'POST', headers: { 'X-API-Key': 'k' } })
    expect((init?.body as FormData).get('file')).toMatchObject({ name: 'kho.csv', size: 1 })
    expect(sent.answers).toMatchObject([{ status: 200, body: ANSWER }])
    const later = ask(FOLLOW, 'one')
    await later.done()
    expect(later.answers).toEqual([null])
  })

  it('goes on for a page that was closed, and tells the one that is opened next', async () => {
    const open = new Set(['one'])
    const ask = startWorker(open, request)
    const sent = ask(upload, 'one')
    open.delete('one')
    open.add('two')
    const joined = ask(FOLLOW, 'two')
    answerNow(answered())
    await Promise.all([sent.done(), joined.done()])

    expect(joined.answers).toMatchObject([{ name: 'kho.csv', size: 1 }, { body: ANSWER }])
  })

  it('keeps what became of a file until a page asks, and tells it once', async () => {
    const ask = startWorker(new Set(), request)
    const sent = ask(upload, 'closed')
    answerNow(answered(422))
    await sent.done()

    const first = ask(FOLLOW, 'two')
    await first.done()
    const second = ask(FOLLOW, 'two')
    await second.done()
    expect(first.answers).toMatchObject([{ name: 'kho.csv' }, { status: 422, body: ANSWER }])
    expect(second.answers).toEqual([null])
  })

  it('tells a page that opens while the answer is kept what it was', async () => {
    const stored = new Map<string, Response>()
    const ask = startWorker(new Set(['two']), request, stored)
    const sent = ask(upload, 'closed')
    await nextTask()
    let joined: ReturnType<typeof ask> | undefined
    stored.set = (key, value) => {
      joined = ask(FOLLOW, 'two')
      return Map.prototype.set.call(stored, key, value)
    }
    answerNow(answered())
    await sent.done()
    await joined?.done()
    expect(joined?.answers).toMatchObject([{ name: 'kho.csv' }, { body: ANSWER }])
  })

  it('says after a shutdown of the browser that the file did not arrive', async () => {
    const stored = new Map<string, Response>()
    startWorker(new Set(['one']), request, stored)(upload, 'one')
    await nextTask()

    const asked = startWorker(new Set(['two']), request, stored)(FOLLOW, 'two')
    await asked.done()
    expect(asked.answers).toEqual([{ name: 'kho.csv', size: 1 }, null])
  })

  it('tells whether an upload still runs', async () => {
    const ask = startWorker(new Set(['one']), request)
    const sent = ask(upload, 'one')
    expect(ask({ task: 'ping' }, 'one').answers).toEqual([true])
    answerNow(answered())
    await sent.done()
    expect(ask({ task: 'ping' }, 'one').answers).toEqual([false])
  })
})

/** Both ways to send a file, which must do the same when something goes wrong. */
const WAYS: [string, (sent: File, request: typeof fetch) => Promise<number | null>][] = [
  [
    'the worker',
    async (sent, request) => {
      const { answers, done } = startWorker(new Set(['one']), request)({ ...upload, file: sent }, 'one')
      await done()
      return (answers[0] as { status: number } | null)?.status ?? null
    },
  ],
  [
    'the page',
    async (sent, request) => {
      vi.stubGlobal('fetch', request)
      return sendInBackground(sent, URL_, { method: 'POST' }).then(({ status }) => status, () => null)
    },
  ],
]

describe.each(WAYS)('%s, when the server cannot be reached', (_, send) => {
  async function result(sent: File, request: typeof fetch) {
    let isDone = false
    const status = send(sent, request).finally(() => (isDone = true))
    while (!isDone) {
      await vi.runAllTimersAsync()
      await nextTask()
    }
    return status
  }

  it('sends the file again until the server is back', async () => {
    const request = vi.fn<typeof fetch>().mockImplementationOnce(notReached)
    request.mockResolvedValueOnce(ofAProxy()).mockResolvedValueOnce(answered(408))
    request.mockImplementation(async () => answered())
    expect(await result(file, request)).toBe(200)
    expect(request).toHaveBeenCalledTimes(4)
  })

  it('gives up after the last pause', async () => {
    const request = vi.fn<typeof fetch>(notReached)
    expect(await result(file, request)).toBeNull()
    expect(request).toHaveBeenCalledTimes(RETRY_AFTER_MS.length + 1)
  })

  it('does not send again what the server itself refused', async () => {
    const request = vi.fn<typeof fetch>(async () => answered(502))
    expect(await result(file, request)).toBe(502)
    expect(request).toHaveBeenCalledTimes(1)
  })

  it('stops when the file was changed', async () => {
    const request = vi.fn<typeof fetch>(notReached)
    expect(await result(changedFile(), request)).toBeNull()
    expect(request.mock.calls.length).toBeLessThanOrEqual(2)
  })
})

describe('the page with a worker', () => {
  const PATH = '/api'

  /** A browser whose worker reacts to each message like this. */
  function browserWith(onMessage: (data: { task: string }, port: MessagePort) => void) {
    const postMessage = vi.fn((data: { task: string }, [port]: MessagePort[]) => onMessage(data, port))
    const registration = { active: { postMessage } }
    vi.stubGlobal('navigator', { serviceWorker: { register: async () => registration, ready: registration } })
    vi.stubGlobal('location', { href: 'https://example.com/' })
    return () => postMessage.mock.calls.map(([{ task }]) => task)
  }

  async function passTime() {
    for (let i = 0; i < 4; i++) {
      await vi.advanceTimersByTimeAsync(CHECK_WORKER_MS)
      await nextTask()
      await nextTask()
    }
  }

  it.each([
    ['ended by the browser', (data: { task: string }, port: MessagePort) => data.task === 'ping' && port.postMessage(false)],
    ['removed', () => {}],
  ])('sends the file itself when the worker was %s', async (_, onMessage) => {
    const tasks = browserWith(onMessage)
    const request = vi.fn<typeof fetch>(async () => answered())
    vi.stubGlobal('fetch', request)
    const sent = sendInBackground(file, PATH, { method: 'POST' })
    await nextTask()
    expect(canLeaveWhileSending).toBe(true)
    expect(request).not.toHaveBeenCalled()
    await passTime()
    expect((await sent).status).toBe(200)
    // The worker has to forget the file, or the next page would say that it did not arrive.
    expect(tasks().at(-1)).toBe('follow')
  })

  it('waits as long as the worker sends', async () => {
    let answer = () => {}
    browserWith(({ task }, port) => {
      if (task === 'ping') port.postMessage(true)
      else answer = () => port.postMessage({ status: 200, headers: [], body: ANSWER })
    })
    const request = vi.fn<typeof fetch>()
    vi.stubGlobal('fetch', request)
    const sent = sendInBackground(file, PATH, { method: 'POST' })
    await nextTask()
    await passTime()
    answer()
    expect(await (await sent).json()).toEqual({ places: 2 })
    expect(request).not.toHaveBeenCalled()
  })

  it('does not promise that the page can be closed when the browser refuses the worker', async () => {
    vi.stubGlobal('navigator', { serviceWorker: { register: () => Promise.reject(new DOMException()) } })
    expect(await findUpload()).toBeNull()
    expect(canLeaveWhileSending).toBe(false)
  })
})
