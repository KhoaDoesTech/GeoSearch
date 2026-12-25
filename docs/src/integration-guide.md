# Integration

Your application sends what the user typed and gets **your places** and those of **VietMap**, already merged into one ranked list, as JSON. Any language that can send an HTTP request can use it.

![A page can call GeoSearch through your backend or directly](images/integration-paths.svg)

- **Through your backend:** the usual way. Choose it when users sign in or your places are not public.
- **Directly:** the shortest way for public places. A page needs [permission for its origin](#calls-from-a-browser), an [app](#apps-for-ios-and-android) needs HTTPS.

Data is only ever changed from a server, because that needs the admin key.

> [!TIP]
> An AI coding assistant can do the integration. [integrate-geosearch.md]({{repository}}/blob/main/docs/prompts/integrate-geosearch.md) in the folder `docs/prompts` is a complete task for it: fill in the blanks at the top and paste the whole text. Never add a key. Review the changes like those of a colleague, with the list [Before you go live](#before-you-go-live).

## First request

You need the address of a running server. The [download](deployment-guide.md#download) starts one on your computer in a few minutes. The examples use its sample `places-basic.xlsx`.

```bash title="Search near a position"
curl -G http://localhost:8080/api/v1/autocomplete \
  --data-urlencode "text=tran phu" \
  --data-urlencode "focus=10.7769,106.7009" \
  --data-urlencode "limit=5"
```

![Two results as a user sees them, and the fields they come from](images/result-shown.svg)

The opening hours are a column of your own file. `places-basic.xlsx` has none, `places-10000.xlsx` does.

Use `/autocomplete` for suggestions and for the list after Enter. `/search` returns the same list with scores and is meant for tuning. These parameters matter most, the [API reference](api-reference.md#search-parameters) has all of them:

<!-- cols: 20 80 -->

| Parameter | Recommendation |
|---|---|
| `text` | As typed, with or without accents |
| `focus` | Position of the user or centre of the map. It improves the results more than anything else |
| `limit` | 5 to 10 for suggestions, 20 to 50 for a page of results |
| `sources` | `dataset` to choose only among your places, or when `GET /api/v1/info` says that VietMap is not enabled |

On <http://localhost:8080/scalar> you can try all requests in the browser.

## Search while the user types

![Only the last text is searched, and the old list stays until the new one is there](images/typing.svg)

| Rule | Reason |
|---|---|
| Wait 200 ms after the last key, start at 2 characters | Fewer requests, less VietMap quota |
| Cancel the previous request and drop its answer | Answers can arrive in another order |
| Keep the old list while loading, stop after 5 seconds | No flicker, no endless waiting |
| Search during composition, but ignore Enter and arrow keys while `event.isComposing` is true | Vietnamese keyboards compose words over several keys |
| Do not search again after a choice | The field then holds the chosen place |

This module follows the rules. It has no dependencies and runs in browsers from March 2024 on.

```js title="geosearch.js"
const BASE_URL = 'http://localhost:8080'

/**
 * Returns a function to call with the text after every change. `onChange` gets
 * { state: 'idle' | 'loading' | 'results' | 'empty' | 'failed', results }.
 */
export function placeSearch(onChange) {
  let results = []
  let timer
  let request
  let pausedUntil = 0

  const show = (state, next = results) => {
    results = next
    onChange({ state, results })
  }

  async function search(text, parameters, { signal }) {
    try {
      const query = new URLSearchParams({ limit: 8, ...parameters, text: text.slice(0, 200) })
      const response = await fetch(`${BASE_URL}/api/v1/autocomplete?${query}`, {
        signal: AbortSignal.any([signal, AbortSignal.timeout(5000)]),
      })
      if (response.status === 429) {
        pausedUntil = Date.now() + 1000 * (Number(response.headers.get('Retry-After')) || 5)
        schedule(text, parameters)
      }
      if (!response.ok) throw new Error(`GeoSearch answered ${response.status}`)
      const answer = await response.json()
      if (signal.aborted) return
      const sourceError = answer.dataset_error ?? answer.vietmap_error
      if (sourceError) console.warn(sourceError)
      if (answer.results.length) show('results', answer.results)
      else show(sourceError ? 'failed' : 'empty', [])
    } catch (error) {
      if (signal.aborted) return
      console.warn(error)
      show('failed', [])
    }
  }

  function schedule(text, parameters) {
    const current = (request = new AbortController())
    const wait = Math.max(200, pausedUntil - Date.now())
    timer = setTimeout(() => search(text, parameters, current), wait)
  }

  return function typed(text, parameters = {}) {
    clearTimeout(timer)
    request?.abort()
    if (text.trim().length < 2) return show('idle', [])
    show('loading')
    schedule(text.trim(), parameters)
  }
}
```

The page needs an `<input id="place">` with a label, a `<p id="status" role="status">` and a `<div id="places">`:

```js title="Use it"
import { placeSearch } from './geosearch.js'

const input = document.querySelector('#place')
const list = document.querySelector('#places')
const status = document.querySelector('#status')
const messages = {
  loading: 'Searching …',
  empty: 'No place found.',
  failed: 'The search does not answer. Try again.',
}

const typed = placeSearch(({ state, results }) => {
  status.textContent = messages[state] ?? ''
  list.replaceChildren(...results.map((place) => {
    const button = document.createElement('button')
    button.type = 'button'
    button.textContent = place.display // As text, never as HTML.
    button.onclick = () => {
      input.value = place.display
      typed('') // Clears the list. Remember the chosen place here.
    }
    return button
  }))
})

input.addEventListener('input', () => typed(input.value, { focus: '10.7769,106.7009' }))
```

- **All five states** need a look of their own. When only one source has failed, the state is `results`: show them and keep the text of the error in the log.
- **Keyboard and screen readers:** use the combobox of your component library or the [combobox pattern](https://www.w3.org/WAI/ARIA/apg/patterns/combobox/) of WAI-ARIA. Switch off the filter of the library, because GeoSearch also finds `nhathuoc` for "Nhà Thuốc".
- **React:** create the search once in an effect, call `typed` when the text changes, and return `() => typed('')` so that a request ends with the component.
- **Apps:** the same rules, see [Apps for iOS and Android](#apps-for-ios-and-android).

## Use the chosen place

| | Your place | VietMap |
|---|---|---|
| `source` | `dataset` | `vietmap` |
| Save | `id` | `ref_id`, unchanged |
| Position | `point`, latitude first | Not included, see below |
| Your columns | `payload`, all values as text | `null` |

Also save `display`, so that an order stays readable when the place is renamed later. A place of yours can have a `ref_id` too, because GeoSearch merges it with the same place of VietMap. Identify it by `id`.

**Position of a VietMap result.** Only when you need it and after the user has chosen, your server calls the Place API v4 of VietMap with your VietMap key and the `ref_id` as the parameter `refid`. The answer has `lat` and `lng`. Each call counts towards your quota. See the [documentation of VietMap](https://maps.vietmap.vn/docs/map-api/place-v4/).

**Old and new addresses.** In July 2025 provinces were merged and districts abolished. Users find a place by both forms, and `display_type` decides which one they see:

| `display_type` | The same place |
|---|---|
| `1` | 197 Trần Phú, Phường Chợ Quán, Thành phố Hồ Chí Minh |
| `2` | 197 Trần Phú, Phường 4, Quận 5, Thành phố Hồ Chí Minh |
| `3`, the default | Your places as in your data, VietMap in the form of the typed text |

## Coming from VietMap Autocomplete

GeoSearch takes the parameters of VietMap Autocomplete v4 and returns its fields under the same names. This is different:

| | VietMap Autocomplete v4 | GeoSearch |
|---|---|---|
| Address | `https://maps.vietmap.vn/api/autocomplete/v4` | `/api/v1/autocomplete` on your server |
| Key | `apikey` in every call | None, the server has it |
| Answer | A list | An object with the list in `results` |
| Length of the list | Up to 10 | `limit`, 20 unless you send another one |
| New fields | | `source`, `id`, `point` and `payload`, for [your places](#use-the-chosen-place) |
| Without `focus` | `distance` is `0` | `distance` is `null` |
| Fields that are left out | `is_match_address`, `partner_code` | |

Send the same `display_type` as before. Without your own places, `results` has the places of VietMap with the same content and in the same order.

## Apps for iOS and Android

An app calls the same address as a page and needs no key. The [rules for typing](#search-while-the-user-types) apply here too, and the samples follow them.

### Address of the server

<!-- cols: 26 34 40 -->

| The app runs in | Address of the server | Allow HTTP for the test |
|---|---|---|
| iOS simulator | `http://localhost:8080` | `NSAllowsLocalNetworking`, see below |
| Android emulator | `http://10.0.2.2:8080`, the computer it runs on | Network security configuration, see below |
| A phone in your network | Address of the computer, such as `http://192.168.1.20:8080` | The same. iOS also asks the user for access to the local network |
| The app store | `https://geosearch.example.com` | Not needed, use only HTTPS |

Both systems refuse HTTP without encryption by default. Allow it only for tests:

```xml title="iOS: Info.plist"
<key>NSAppTransportSecurity</key>
<dict>
  <key>NSAllowsLocalNetworking</key><true/>
</dict>
```

```xml title="Android: app/src/debug/res/xml/network_security_config.xml"
<network-security-config>
  <domain-config cleartextTrafficPermitted="true">
    <domain includeSubdomains="false">10.0.2.2</domain>
    <domain includeSubdomains="false">192.168.1.20</domain> <!-- your computer, for a phone -->
  </domain-config>
</network-security-config>
```

On Android, `app/src/debug/AndroidManifest.xml` names this file: `<application android:networkSecurityConfig="@xml/network_security_config" />`. The published app does not contain what is in `debug`.

> [!WARNING]
> Never put the admin key or the VietMap key into an app. Everyone who has the app can read them. Changes go through your backend.

### Swift

For iOS 16 or newer, without other libraries:

```swift title="GeoSearch.swift"
import Foundation

struct SearchAnswer: Decodable {
    let results: [Place]
    let datasetError: String?
    let vietmapError: String?
}

/// `id` is nil for VietMap, `point` too. `payload` has all columns of a place of your own.
struct Place: Decodable {
    let source: String
    let id: String?
    let refId: String?
    let display: String
    let point: String?
    let payload: [String: String]?

    /// Identifies the place in a list.
    var key: String { "\(source) \(id ?? refId ?? display)" }
}

struct GeoSearch {
    /// For example https://geosearch.example.com
    let server: URL

    /// - Parameter focus: position of the user as "lat,lng"
    func search(_ text: String, focus: String? = nil) async throws -> SearchAnswer {
        var parameters = [
            URLQueryItem(name: "text", value: String(text.prefix(200))),
            URLQueryItem(name: "limit", value: "8"),
        ]
        if let focus { parameters.append(URLQueryItem(name: "focus", value: focus)) }
        let address = server.appending(path: "api/v1/autocomplete")
            .appending(queryItems: parameters)

        let request = URLRequest(url: address, timeoutInterval: 5)
        let (data, response) = try await URLSession.shared.data(for: request)
        guard (response as? HTTPURLResponse)?.statusCode == 200 else {
            throw URLError(.badServerResponse)
        }
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        return try decoder.decode(SearchAnswer.self, from: data)
    }
}
```

In SwiftUI, `.task(id:)` cancels the search of an older text by itself:

```swift title="PlaceField.swift"
import SwiftUI

struct PlaceField: View {
    let geosearch: GeoSearch
    let onChoose: (Place) -> Void

    @State private var text = ""
    @State private var places: [Place] = []
    @State private var failed = false

    var body: some View {
        List {
            TextField("Place or address", text: $text)
                .autocorrectionDisabled()
            if failed { Text("The search does not answer. Try again.") }
            ForEach(places, id: \.key) { place in
                Button(place.display) { onChoose(place) }
            }
        }
        .task(id: text) { await search() } // A new text cancels the search of the one before.
    }

    @MainActor
    private func search() async {
        let typed = text.trimmingCharacters(in: .whitespaces)
        do {
            var found: [Place] = []
            if typed.count >= 2 {
                try await Task.sleep(for: .milliseconds(200))
                found = try await geosearch.search(typed).results
            }
            try Task.checkCancellation()
            places = found
            failed = false
        } catch {
            if Task.isCancelled { return }
            places = []
            failed = true
        }
    }
}
```

### Kotlin

The app needs the permission `android.permission.INTERNET` and the library `kotlinx-coroutines-android`, which most apps have already. `HttpURLConnection` and `org.json` are part of Android.

```kotlin title="GeoSearch.kt"
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONException
import org.json.JSONObject

/** [id] is null for VietMap, [point] too. [payload] has all columns of a place of your own. */
data class Place(
    val source: String,
    val id: String?,
    val refId: String?,
    val display: String,
    val point: String?,
    val payload: JSONObject?,
)

data class SearchState(val places: List<Place> = emptyList(), val failed: Boolean = false)

/** @param server for example https://geosearch.example.com */
class GeoSearch(private val server: String) {

    /** @param focus position of the user as "lat,lng" */
    suspend fun search(text: String, focus: String? = null): List<Place> = coroutineScope {
        val parameters = listOfNotNull(
            "text" to text.take(200),
            "limit" to "8",
            focus?.let { "focus" to it },
        )
        val query = parameters.joinToString("&") { (name, value) ->
            name + "=" + URLEncoder.encode(value, "UTF-8")
        }
        val address = URL("$server/api/v1/autocomplete?$query")
        val connection = address.openConnection() as HttpURLConnection
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        val answer = async(Dispatchers.IO) { read(connection) }
        try {
            answer.await()
        } catch (cancelled: CancellationException) {
            connection.disconnect() // Otherwise the next search waits for this one.
            throw cancelled
        }
    }

    /** Searches 200 ms after the last change of the text, and drops the answer to an older one. */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    fun results(text: Flow<String>, focus: String? = null): Flow<SearchState> =
        text.debounce(200).mapLatest { typed ->
            try {
                SearchState(if (typed.trim().length < 2) emptyList() else search(typed, focus))
            } catch (error: IOException) {
                SearchState(failed = true)
            }
        }

    private fun read(connection: HttpURLConnection): List<Place> {
        val status = connection.responseCode
        if (status != 200) throw IOException("GeoSearch answered $status")
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        try {
            val places = JSONObject(body).getJSONArray("results")
            return List(places.length()) { placeOf(places.getJSONObject(it)) }
        } catch (error: JSONException) {
            throw IOException("This is not an answer of GeoSearch", error)
        }
    }

    private fun placeOf(json: JSONObject) = Place(
        source = json.getString("source"),
        id = json.text("id"),
        refId = json.text("ref_id"),
        display = json.getString("display"),
        point = json.text("point"),
        payload = json.optJSONObject("payload"),
    )

    // optString would make the text "null" of a null.
    private fun JSONObject.text(name: String) = if (isNull(name)) null else getString(name)
}
```

```kotlin title="PlaceViewModel.kt"
class PlaceViewModel : ViewModel() {
    val text = MutableStateFlow("")
    val state = GeoSearch("https://geosearch.example.com").results(text)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SearchState())
}
```

**Flutter, React Native and others:** send the same request and follow the same rules, or [generate a client](#generate-a-typed-client).

## Call it from a server

Create one client and use it for all requests, because it reuses connections.

### Java

```java title="GeoSearchClient.java, Java 21 with Jackson"
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

public final class GeoSearchClient {

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();
    private final String baseUrl;

    public GeoSearchClient(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    /** @param focus "lat,lng" */
    public JsonNode search(String text, String focus) throws IOException, InterruptedException {
        URI uri = URI.create(baseUrl + "/api/v1/autocomplete?text="
                + URLEncoder.encode(text, StandardCharsets.UTF_8) + "&focus=" + focus);
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("GeoSearch answered " + response.statusCode());
        }
        return json.readTree(response.body());
    }
}
```

```java title="Use it"
for (JsonNode place : client.search("trần phú", "10.7769,106.7009").get("results")) {
    System.out.println(place.get("display").asText());
}
```

### C\#

```csharp title="Program.cs, .NET 8 or newer"
using System.Net.Http.Json;
using System.Text.Json;

var json = new JsonSerializerOptions { PropertyNamingPolicy = JsonNamingPolicy.SnakeCaseLower };
var http = new HttpClient
{
    BaseAddress = new Uri("http://localhost:8080"),
    Timeout = TimeSpan.FromSeconds(5),
};

var text = Uri.EscapeDataString("trần phú");
var answer = await http.GetFromJsonAsync<Answer>(
    $"/api/v1/autocomplete?text={text}&focus=10.7769,106.7009", json);
foreach (var place in answer!.Results) Console.WriteLine(place.Display);

record Answer(List<Place> Results, string? DatasetError, string? VietmapError);
record Place(string Source, string? Id, string? RefId, string Display, string? Point);
```

### Python

```python title="geosearch.py, Python 3.10 or newer"
import json
import urllib.parse
import urllib.request

BASE_URL = "http://localhost:8080"

def search(text, **parameters):
    query = urllib.parse.urlencode({"text": text[:200], **parameters})
    with urllib.request.urlopen(f"{BASE_URL}/api/v1/autocomplete?{query}", timeout=5) as response:
        return json.load(response)

if __name__ == "__main__":
    for place in search("trần phú", focus="10.7769,106.7009")["results"]:
        print(place["display"])
```

### A proxy for your page

Your page calls your backend, and the backend calls GeoSearch. This example is for Node.js:

```js title="proxy.mjs"
import { createServer } from 'node:http'

const GEOSEARCH = process.env.GEOSEARCH_URL ?? 'http://localhost:8080'
const ALLOWED = ['text', 'focus', 'limit']

createServer(async (request, response) => {
  const url = new URL(`http://localhost${request.url}`)
  if (request.method !== 'GET' || url.pathname !== '/places') return response.writeHead(404).end()
  // Check the session of the user here.
  const query = new URLSearchParams(
    [...url.searchParams].filter(([name]) => ALLOWED.includes(name)),
  )
  try {
    const answer = await fetch(`${GEOSEARCH}/api/v1/autocomplete?${query}`, {
      signal: AbortSignal.timeout(5000),
    })
    const headers = { 'Content-Type': answer.headers.get('Content-Type') ?? 'text/plain' }
    const retryAfter = answer.headers.get('Retry-After')
    if (retryAfter) headers['Retry-After'] = retryAfter
    const body = await answer.text()
    response.writeHead(answer.status, headers).end(body)
  } catch (error) {
    console.error('GeoSearch does not answer:', error.name)
    response.writeHead(502).end()
  }
}).listen(3000)
```

> [!IMPORTANT]
> Forward only what the page needs, and never the admin key. All users now share the [request limit](api-reference.md#request-limits) of one address: ask the administrator to raise it, and limit each user in your backend.

### Generate a typed client

Each release has the file `openapi.json`, and a running server has it on <http://localhost:8080/openapi>. OpenAPI Generator creates clients for most languages from it. For TypeScript this is enough. With the module setting `nodenext`, import `./geosearch-api.js`.

```bash
npm install openapi-fetch
npm install --save-dev openapi-typescript typescript
npx openapi-typescript openapi.json --output src/geosearch-api.d.ts
```

```ts title="search.ts"
import createClient from 'openapi-fetch'
import type { paths } from './geosearch-api'

const geosearch = createClient<paths>({ baseUrl: 'http://localhost:8080' })
const { data, error } = await geosearch.GET('/api/v1/autocomplete', {
  params: { query: { text: 'trần phú', limit: 5 } },
})
if (error) throw new Error(error.detail)
for (const place of data.results) console.log(place.display)
```

## Keep your data up to date

![Three ways to send data, which can be combined](images/sending-data.svg)

The chapter [Your data](data-guide.md) has the columns, and the ways without code: import folder and PostgreSQL.

```bash title="Add or update places"
curl -X POST http://localhost:8080/api/v1/dataset/places \
  -H "X-API-Key: $GEOSEARCH_ADMIN_KEY" -H "Content-Type: application/json" \
  --data-binary @places.json
```

```json title="places.json"
[
  { "Id": "SHOP-1", "Name": "Cửa Hàng Trần Phú", "Point": "10.757,106.676",
    "Address": "197 Trần Phú, Phường 4, Quận 5, TP.HCM", "Phone": "028 0000 1234" }
]
```

- **Repeating is safe.** The `Id` decides: a known one is replaced, a new one is added, and the same data again changes nothing. After a timeout simply send the request again.
- **Check `skipped` in the answer.** Status 200 does not mean that every row was taken.
- **Send many places in one request.** The number of changes per minute is limited.
- **Delete what is gone:** `DELETE /api/v1/dataset/places?id=SHOP-1&id=SHOP-2`, at most 200 ids at a time.

### Files from a scheduled job

When the other system writes Excel, CSV or JSON files, one command sends them. It waits when the server is busy and reports a failure by its exit code:

```bash
./geosearch.sh import shops.csv
```

`--replace` makes all places equal to the file. Put `./geosearch.sh validate shops.csv &&` in front if nothing should be sent when a row is wrong: `import` alone takes the good rows and skips the others. See [how to call it](command-line-reference.md#call-a-command) on Windows and with Docker.

### Complete list from a program

This program makes GeoSearch hold exactly the places of your system. It is meant for one sender, because `PUT` also removes what others have sent. With a database, add `?delete_missing=true` to the address, otherwise a request that deletes rows is refused with 409.

```python title="nightly_sync.py"
import json
import os
import sys
import time
import urllib.error
import urllib.request

URL = os.environ.get("GEOSEARCH_URL", "http://localhost:8080") + "/api/v1/dataset"
KEY = os.environ.get("GEOSEARCH_ADMIN_KEY", "")
HEADERS = {"Content-Type": "application/json", "X-API-Key": KEY}
MIN_PLACES = int(os.environ.get("MIN_PLACES", "1"))

def load_places():
    """Replace this with a query to your own system."""
    with open("places.json", encoding="utf-8") as file:
        return json.load(file)

def replace_all(places):
    request = urllib.request.Request(URL, json.dumps(places).encode(), HEADERS, method="PUT")
    for wait in (10, 20, 40, 80, None):
        try:
            with urllib.request.urlopen(request, timeout=600) as response:
                return json.load(response)
        except urllib.error.HTTPError as error:
            problem = f"{error.code} {error.read().decode(errors='replace')}"
            if error.code not in (429, 502, 503, 504):
                sys.exit(f"GeoSearch refused the places: {problem}")
            wait = wait and int(error.headers.get("Retry-After", wait))
        except OSError as error:
            problem = error
        print(f"GeoSearch does not take the places: {problem}", file=sys.stderr)
        if wait is None:
            sys.exit(1)
        time.sleep(wait)

places = load_places()
if len(places) < MIN_PLACES:  # More likely a broken export than a real change.
    sys.exit(f"Only {len(places)} places, nothing was sent")
result = replace_all(places)
print({name: result[name] for name in ("places", "added", "replaced", "removed", "skipped")})
for row in result["skipped_rows"]:
    print(f"Skipped record {row['row']}: {row['reason']}", file=sys.stderr)
```

## When something fails

Decide by the status and by `code` in the answer, never by the text in `detail`. Log `request_id`, with which the administrator finds the request. A proxy can send errors that are not JSON. See all [error codes](api-reference.md#error-codes).

<!-- cols: 34 33 33 -->

| Answer | Searching | Changing data |
|---|---|---|
| 200 with `vietmap_error` or `dataset_error` | Show the other results, do not repeat | |
| 429 | Wait the seconds of `Retry-After` | The same |
| 401, 403 | Origin not allowed, see below | Check the key or the origin |
| Other 4xx | Never repeat, correct the request | The same |
| 500 | Show a message, report `request_id` | Repeat once, then report it |
| 502, 503, 504, timeout | Show a message, let the user try again | Repeat after 10, 20, 40 … seconds |

## Security

> [!WARNING]
> Searching needs no key, and results contain every column of your data. If your places are not public, let only your backend reach GeoSearch, and do not load columns that users must not see.

- **VietMap quota:** everyone who can search also uses up the quota of your VietMap key. When users do not search directly, let only your backend reach GeoSearch. Otherwise lower [`GEOSEARCH_API_REQUESTS_PER_MINUTE`](configuration-reference.md#request-limits), the limit for each client address.
- **Admin key:** only in programs on a server, from an environment variable or a secret store, and only over HTTPS. A key in a page or an app is public, also in a variable such as `VITE_…` or `NEXT_PUBLIC_…`.
- **Privacy:** what people search for and where they are is personal. GeoSearch does not log it. Check the access logs of your proxy, which often hold complete URLs. The text and the rounded focus are sent to VietMap, unless you use `sources=dataset`.

## Calls from a browser

A page on another origin may only read the answers when the administrator adds the origin to the setting [`GEOSEARCH_ALLOWED_ORIGINS`](configuration-reference.md#security). An origin is the protocol, the host name and the port. Nothing has to be set when your backend calls GeoSearch, or when a reverse proxy serves both under one address. A page on HTTPS can only call GeoSearch on HTTPS.

## Before you go live

<!-- cols: 7 93 -->

| | Check |
|---|---|
| ☐ | Typing a word quickly sends one request, and the list always belongs to the current text |
| ☐ | A VietMap result can be chosen although it has no `point` |
| ☐ | An error of one source, no result, a stopped server and 429 each look as intended |
| ☐ | The field works with the keyboard alone |
| ☐ | The built page or app does not contain the admin key |
| ☐ | The request limit fits when all users come through your backend |
| ☐ | Unknown fields are ignored, because later versions can add some |
| ☐ | Failed synchronisations and skipped rows reach a person |
