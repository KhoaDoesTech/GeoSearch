/**
 * A file is sent again after these pauses while the server cannot be reached, long enough for it to restart. This is
 * safe, because the places of a file replace those with the same Id.
 */
export const RETRY_AFTER_MS = [1_000, 3_000, 6_000, 10_000, 20_000]
/** How often a page asks whether the worker still sends its file: a browser gives it about five minutes for one. */
export const CHECK_WORKER_MS = 20_000
/** What a browser still sends for a page that was closed, a little below the 64 KB that all of them allow. */
export const MAX_KEEPALIVE_BYTES = 60_000

export interface SentFile {
  name: string
  size: number
}

/** What public/upload-worker.js answers, null when the server was not reached. */
type Answer = { status: number; headers: [string, string][]; body: string } | null

function responseOf(answer: Answer): Response {
  if (!answer) throw new TypeError('The server was not reached')
  return new Response(answer.body, answer)
}

/** Whether a file arrives also when the page is closed. False until the worker was found. */
export let canLeaveWhileSending = false

/** Looked up each time, because the browser can replace or remove the worker while the page is open. */
async function findWorker(): Promise<ServiceWorker | null> {
  let worker: ServiceWorker | null = null
  try {
    await navigator.serviceWorker.register(`${import.meta.env.BASE_URL}upload-worker.js`)
    worker = (await navigator.serviceWorker.ready).active
  } catch {
    // Only allowed on this computer or with HTTPS and a valid certificate, and the user can forbid it.
  }
  canLeaveWhileSending = worker !== null
  return worker
}

/** The answers to one message, in their order. */
function ask(to: ServiceWorker, message: { task: 'send' | 'follow' | 'ping' } & Record<string, unknown>) {
  const { port1, port2 } = new MessageChannel()
  const answers: unknown[] = []
  let wake = () => {}
  port1.onmessage = ({ data }) => {
    answers.push(data)
    wake()
  }
  to.postMessage(message, [port2])
  return async () => {
    if (!answers.length) await new Promise<void>((resolve) => (wake = resolve))
    return answers.shift()
  }
}

/** @returns the answer to an upload, or null when the browser has ended the worker before there was one */
async function answerOf(to: ServiceWorker, answer: Promise<unknown>): Promise<Response | null> {
  let timer: ReturnType<typeof setInterval> | undefined
  const ended = new Promise<null>((resolve) => {
    let isSending = true
    timer = setInterval(async () => {
      if (!isSending) return resolve(null)
      // Stays so when nothing answers, as after the user has cleared the data of the browser.
      isSending = false
      isSending = Boolean(await ask(to, { task: 'ping' })())
    }, CHECK_WORKER_MS)
  })
  try {
    return await Promise.race([answer.then((given) => responseOf(given as Answer)), ended])
  } finally {
    clearInterval(timer)
  }
}

/** Sends a file so that it arrives also when the page is closed or the server is restarted meanwhile. */
export async function sendInBackground(file: File, url: string, { method, headers }: RequestInit): Promise<Response> {
  const to = await findWorker()
  if (!to) return sendFromPage(file, url, { method, headers })
  const request = { url: new URL(url, location.href).href, method, headers, waits: RETRY_AFTER_MS }
  const answer = await answerOf(to, ask(to, { task: 'send', file, ...request })())
  if (answer) return answer
  // A page can take as long as the network needs.
  const response = await sendFromPage(file, url, { method, headers })
  // Takes away what the worker kept, or the next page would say that the file did not arrive.
  ask(to, { task: 'follow' })
  return response
}

/** The same without a service worker, so only while the page is open. */
async function sendFromPage(file: File, url: string, init: RequestInit): Promise<Response> {
  const body = new FormData()
  body.append('file', file)
  const keepalive = file.size < MAX_KEEPALIVE_BYTES
  const attempt = () => fetch(url, { ...init, body, keepalive })
  for (const wait of RETRY_AFTER_MS) {
    const response = await attempt().catch(() => null)
    if (response && !isWorthRepeating(response)) return response
    if (!(await isReadable(file))) break
    await new Promise((resolve) => setTimeout(resolve, wait))
  }
  return attempt()
}

/** After a pause of the network, or when a proxy answered for the server, which puts its id on every response. */
const isWorthRepeating = ({ status, headers }: Response) =>
  status === 408 || ((status === 502 || status === 503) && !headers.has('X-Request-Id'))

/** A browser does not send a file that was changed after it was chosen. */
export const isReadable = (file: File) =>
  file.slice(0, 1).arrayBuffer().then(
    () => true,
    () => false,
  )

/** The file that was being sent when the page was closed, null without one. Its answer is told once. */
export async function findUpload(): Promise<{ file: SentFile; response: Promise<Response> } | null> {
  const to = await findWorker()
  if (!to) return null
  const next = ask(to, { task: 'follow' })
  const file = (await next()) as SentFile | null
  return file && { file, response: answerOf(to, next()).then((answer) => answer ?? responseOf(null)) }
}
