/** Without the slashes at its end, so that paths can be put behind it. */
export const withoutTrailingSlash = (url: string) => url.trim().replace(/\/+$/, '')

/** Where the server is, from VITE_API_URL. Empty when it also serves this page. */
const SERVER = withoutTrailingSlash(import.meta.env.VITE_API_URL ?? '')

/** The version of the API that this page is written for. */
export const API = '/api/v1'

/** The address of a path of the server for requests. */
export const serverUrl = (path: string) => `${SERVER}${path}`

/** The complete address of a path of the server, for links and code that is used outside of this page. */
export const absoluteUrl = (path: string) => new URL(serverUrl(path), location.href).href
