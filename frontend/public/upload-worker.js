/*
 * Sends files to the server, also when the page is closed before all of a file is sent: the browser ends the requests
 * of a page with it, but not those of a service worker. It does nothing else, and requests of the page do not pass here.
 */

const STORE = 'geosearch-upload'
const LAST = '/last-upload'

/** The uploads that run: the file, the pages that wait for the answer, and the answer. */
const running = new Set()

self.addEventListener('message', (event) => {
  const { task, ...rest } = event.data
  const [port] = event.ports
  if (task === 'send') event.waitUntil(send(event.source.id, port, rest))
  else if (task === 'follow') event.waitUntil(follow(event.source.id, port))
  else if (task === 'ping') port.postMessage(running.size > 0)
})

async function send(page, port, { file, ...request }) {
  const { name, size } = file
  const upload = { name, size, pages: [page], answer: sendUntilReached(file, request) }
  running.add(upload)
  // Stays when the browser or the computer is shut down, so that the next page can say that the file did not arrive.
  const remembered = remember({ name, size, answer: null })
  const answer = await upload.answer
  port.postMessage(answer)
  await remembered
  const pages = await Promise.all(upload.pages.map((id) => self.clients.get(id)))
  await remember(pages.some(Boolean) ? null : { name, size, answer })
  // Not before, or a page that opens right now would hear that the file did not arrive.
  running.delete(upload)
}

/** Only for the next page. The upload itself does not need it, also when the browser has no space for it. */
async function remember(last) {
  try {
    const store = await caches.open(STORE)
    await (last ? store.put(LAST, new Response(JSON.stringify(last))) : store.delete(LAST))
  } catch (cause) {
    console.warn('The state of the upload cannot be kept', cause)
  }
}

/** For a page that was opened again: the upload that still runs, or one that ended while there was no page. */
async function follow(page, port) {
  const [upload] = running
  if (upload) {
    upload.pages.push(page)
    port.postMessage({ name: upload.name, size: upload.size })
    port.postMessage(await upload.answer)
    return
  }
  const last = await caches.match(LAST, { cacheName: STORE }).catch(() => null)
  if (!last) return port.postMessage(null)
  const { name, size, answer } = await last.json()
  await remember(null)
  port.postMessage({ name, size })
  port.postMessage(answer)
}

/** @returns the answer, or null when the file cannot be read or the server was not reached */
async function sendUntilReached(file, { waits, ...request }) {
  const body = new FormData()
  try {
    body.append('file', await copyOf(file), file.name)
  } catch {
    return null
  }
  let answer = await attempt(request, body)
  for (const wait of waits) {
    if (answer && !isWorthRepeating(answer)) break
    await new Promise((resolve) => setTimeout(resolve, wait))
    answer = await attempt(request, body)
  }
  return answer
}

/**
 * The browser lets a worker read a file that a page gave it, but refuses to send it when the worker was started by
 * another page. The copy is kept by the browser, on the disk when it is large, and stays the same during all attempts.
 */
const copyOf = (file) => new Response(file).blob()

async function attempt({ url, method, headers }, body) {
  try {
    const response = await fetch(url, { method, headers, body })
    return { status: response.status, headers: [...response.headers], body: await response.text() }
  } catch {
    return null
  }
}

/** After a pause of the network, or when a proxy answered for the server, which puts its id on every response. */
const isWorthRepeating = ({ status, headers }) =>
  status === 408 ||
  ((status === 502 || status === 503) && !headers.some(([name]) => name.toLowerCase() === 'x-request-id'))
