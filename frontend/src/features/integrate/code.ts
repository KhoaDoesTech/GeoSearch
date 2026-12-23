import { withoutTrailingSlash } from '../../shared/api/config'
import { autocompletePath, parametersOf, type SearchOptions } from '../../shared/api/search'
import { isThisMachine } from '../../shared/lib/host'

/**
 * A search as code that can be pasted elsewhere.
 *
 * @param absolute makes the complete address of a path of the server
 */
interface Example {
  text: string
  options: SearchOptions
  absolute: (path: string) => string
}

/** The address has no character that a double quote would not protect, because every parameter is encoded. */
export const curlOf = ({ text, options, absolute }: Example) => `curl "${absolute(autocompletePath(text, options))}"`

/**
 * Loads a file with the command line of the server, called in its folder. It finds a server on its own machine by itself.
 *
 * @param server its address, which can have a path behind a proxy
 */
export function importCommandOf(server: URL, windows: boolean): string {
  const tool = windows ? '.\\geosearch.cmd' : './geosearch.sh'
  const address = isThisMachine(server.hostname) ? '' : ` --url ${withoutTrailingSlash(server.origin + server.pathname)}`
  return `${tool} import places.xlsx${address}`
}

const quote = (value: string) => `'${JSON.stringify(value).slice(1, -1).replace(/\\"/g, '"').replace(/'/g, "\\'")}'`

/** The address without its parameters, and these on their own. */
const requestOf = ({ text, options, absolute }: Example) => ({
  address: absolute(autocompletePath(text, options)).split('?')[0],
  parameters: Object.entries(parametersOf(text, options)),
})

export function javascriptOf(example: Example): string {
  const { address, parameters } = requestOf(example)
  return [
    'const parameters = new URLSearchParams({',
    ...parameters.map(([name, value]) => `  ${name}: ${quote(value)},`),
    '})',
    `const response = await fetch(\`${address}?\${parameters}\`)`,
    'if (!response.ok) throw new Error(`GeoSearch: ${response.status}`)',
    'const { results } = await response.json()',
  ].join('\n')
}

/** For iPhone and iPad. */
export function swiftOf(example: Example): string {
  const { address, parameters } = requestOf(example)
  return [
    'import Foundation',
    '',
    `var address = URLComponents(string: "${address}")!`,
    'address.queryItems = [',
    ...parameters.map(([name, value]) => `    URLQueryItem(name: "${name}", value: ${JSON.stringify(value)}),`),
    ']',
    'let (data, response) = try await URLSession.shared.data(from: address.url!)',
    'guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }',
    'let answer = try JSONSerialization.jsonObject(with: data) as? [String: Any]',
    'let results = answer?["results"] as? [[String: Any]] ?? []',
  ].join('\n')
}

/** For Android, with nothing but what it has built in. */
export function kotlinOf(example: Example): string {
  const { address, parameters } = requestOf(example)
  const literal = (value: string) => JSON.stringify(value).replace(/\$/g, '\\$')
  return [
    'import java.net.HttpURLConnection',
    'import java.net.URL',
    'import java.net.URLEncoder',
    'import org.json.JSONObject',
    '',
    'val query = mapOf(',
    ...parameters.map(([name, value]) => `    "${name}" to ${literal(value)},`),
    ').entries.joinToString("&") { (name, value) -> name + "=" + URLEncoder.encode(value, "UTF-8") }',
    `val connection = URL("${address}?" + query).openConnection() as HttpURLConnection`,
    'check(connection.responseCode == 200) { "GeoSearch: " + connection.responseCode }',
    'val results = JSONObject(connection.inputStream.bufferedReader().readText()).getJSONArray("results")',
  ].join('\n')
}
