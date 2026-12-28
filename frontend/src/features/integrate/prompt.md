# Task: add GeoSearch place search to this application

Add an address and place search field to this existing code base. It uses GeoSearch, a hybrid autocomplete over HTTP: it searches the company's own places and VietMap at the same time and returns both merged into one ranked list.

## Fill in before you start

- GeoSearch address: `<BASE_URL, for example https://geosearch.example.com, or http://localhost:8080 for a test>`
- Framework and language: `<for example React and TypeScript, SwiftUI, Jetpack Compose, or "find out">`
- Where the search field goes: `<page, screen or component>`
- What happens when a place is chosen: `<for example fill the delivery address and move the map>`
- May the user keep a text without choosing a place: `<yes or no>`
- Data to send to GeoSearch: `<none, or: table or file, and how often>`

## How to work

1. Inspect the project first: framework, HTTP client, state, components, styles, language of the interface, tests. Follow its conventions. Add no dependency without need.
2. If a blank is open and the code does not answer it, ask before you write code. If nobody can answer, take the smallest safe option and name it in your summary.
3. Use only the endpoints, parameters and fields below. Do not invent any. The server describes itself at `{BASE_URL}/openapi`, unless that is switched off.
4. Keep the address in the configuration of the project.

## Search API

`GET {BASE_URL}/api/v1/autocomplete`, no key. Query parameters, URL-encoded as UTF-8:

- `text` (required): what the user typed, at most 200 characters.
- `focus`: position of the user or the map centre as `lat,lng`, latitude first. Nearer places rank higher.
- `limit`: 1 to 100, default 20. Use 8 for suggestions.
- `sources`: `dataset` (own places), `vietmap`, or both (default). When `GET {BASE_URL}/api/v1/info` says `"vietmap_enabled": false`, send `dataset`, or every answer has a `vietmap_error`.
- `display_type`: `1` addresses with the administrative units after the 2025 merger, `2` before it, `3` as in the source (default).
- `cityId`, `distId`, `wardId`: only this VietMap province, district or ward.

Response 200. Results have more fields, see `{BASE_URL}/openapi`:

```json
{
  "query": "tran phu",
  "results": [
    {"source": "dataset", "ref_id": "HM-00074", "name": "Siêu Thị Mini Mỹ Hạnh Trần Phú",
     "address": "319 Điện Biên Phủ, Xã Minh Thạnh, Thành phố Hồ Chí Minh",
     "display": "Siêu Thị Mini Mỹ Hạnh Trần Phú, 319 Điện Biên Phủ, Xã Minh Thạnh, Thành phố Hồ Chí Minh",
     "distance": 7.946, "point": "10.718067,106.742185"},
    {"source": "vietmap", "ref_id": "auto:...", "name": "Trần Phú",
     "address": "Phường Chợ Quán, Thành phố Hồ Chí Minh",
     "display": "Trần Phú, Phường Chợ Quán, Thành phố Hồ Chí Minh",
     "distance": 0.8, "point": null}
  ],
  "total": {"dataset": 8, "vietmap": 4},
  "dataset_error": null,
  "vietmap_error": null
}
```

- Keep the order of `results`: it is the ranking. Show `display`.
- `distance` is in kilometres, `null` without `focus`. For VietMap results it is up to 9% longer than the real one.
- Identify a place by `source` and `ref_id` together. `ref_id` is the id in the company's own data for `dataset` and the id of VietMap for `vietmap`: a text to pass on unchanged. Store the chosen `display` as well, not only the id.
- `point` is the text `lat,lng` for own places and `null` for VietMap results. The position of a VietMap result comes from VietMap's Place API v4, called with its `ref_id` from a server that holds the VietMap key, once, after the user chose it: <https://maps.vietmap.vn/docs/map-api/place-v4/>. If the project needs the position and has no such call, say so. Never guess coordinates.
- Other columns of an own place, such as a phone number, are not in the results. `GET {BASE_URL}/api/v1/dataset/places/{id}`, no key, returns a list of its rows, one for each name, with every column as text: `[{"Id": "HM-00074", "Name": "...", "Phone": "028 0000 2767"}]`. The names depend on the data. Call it only after a choice, with the `ref_id` URL-encoded. For an id with `/`, `\`, `;` or `%` use `GET {BASE_URL}/api/v1/dataset/places?id=`.
- `dataset_error` or `vietmap_error` is a text when one source failed. The status is still 200 and the other results are good: show them and log the text, not for users. With no result at all, treat it as failed.

## Errors

Errors are `application/problem+json`: `{"status": 400, "title": "Bad Request", "detail": "...", "code": "INVALID_PARAMETER", "parameter": "limit", "request_id": "..."}`.

- Decide by `code`, never by `detail`. A proxy can answer without JSON: handle that too.
- 429 `RATE_LIMITED`: send nothing for the seconds in the `Retry-After` header (5 without one), then search once for the current text.
- Other 4xx: a mistake in the request. Show the failed state, log `code` and `detail`, do not retry.
- 5xx, network error, timeout: keep the typed text, show a short message and a way to try again. Write `request_id` to the log of the project, if there is one.

## The search field

- Send after 200 ms without typing, from 2 characters after trimming; cut the request at 200. Also search while an input method composes a word, as Vietnamese keyboards do, but ignore Enter and the arrow keys then (`event.isComposing`).
- Cancel the previous request, and ignore an answer that is not for the current text.
- Keep the last list visible while the next one loads. Clear it below 2 characters.
- Time out after 5 seconds.
- Show four different states: loading, results, nothing found, failed (also while waiting after 429).
- Keyboard: arrow keys move, Enter chooses the active option, Escape closes the list. Accessibility on a web page: the WAI-ARIA combobox pattern (`role="combobox"`, `aria-expanded`, `aria-controls`, `aria-activedescendant`, `role="listbox"`, `role="option"`), a label, and a status text for screen readers.
- Interface texts in the language of the application. Insert results as text, never as HTML.
- In a native app, use the search field and list of the platform with its accessibility labels instead of the keyboard and ARIA rules.
- After a choice, write `display` into the field and do not search again for it. Editing the text afterwards ends the choice.

## Apps for iOS and Android

- Call the API directly from the app, with the HTTP client the project has, or `URLSession` and `HttpURLConnection`. No key is needed and no origin has to be allowed.
- Swift: cancel the previous `Task`, in SwiftUI with `.task(id:)`. Kotlin: `debounce` and `mapLatest` on a `Flow`, and cancel the request itself with the coroutine.
- A released app uses HTTPS only. For a test, `localhost` is the phone itself: the Android emulator reaches the computer on `http://10.0.2.2:8080`, a phone needs the address of the computer in the network. Allow HTTP only in the debug build: `NSAllowsLocalNetworking` on iOS, a network security configuration on Android.

## Sending data, only if asked for above

From a server or job, never from a browser or app.

- `POST {BASE_URL}/api/v1/dataset/places` with `Content-Type: application/json` and a list of objects adds places and replaces those with the same `Id`: `[{"Id": "S-1", "Name": "Kho Trần Phú", "Point": "10.757,106.676", "Address": "197 Trần Phú, Phường 4, Quận 5, TP.HCM", "Phone": "028 0000 1234"}]`. Required: `Id`, `Name`, `Point` (or `Lat` and `Lng`). Other fields are kept with the place.
- `DELETE {BASE_URL}/api/v1/dataset/places?id=S-1&id=S-2` removes places. Send at most 200 ids at a time, because long URLs are refused.
- `PUT {BASE_URL}/api/v1/dataset` with the same body replaces all places sent before, by any sender. With a database behind the server, deleting the missing rows needs `?delete_missing=true`, otherwise the answer is 409. Ask before you add it.
- Places that disappeared from the source must be removed: with `PUT` when this is the only sender, otherwise keep a list of the ids you sent and `DELETE` the missing ones.
- Leave out and log records without a position. Send nothing for an empty list, which is refused with 422.
- Send many places in one request: by default 60 changes a minute are allowed, and a request can be as large as the memory of the server. Repeating a request is safe.
- The answer counts `added`, `replaced`, `removed` and `skipped`. Log `skipped_rows` (`row`, `reason`; the first 100): these places were not saved.

## Security

- Requests that change data need the admin key in the header `X-API-Key`. Read it from an environment variable or secret store on the server. Never put it into client code, a public variable (`VITE_`, `NEXT_PUBLIC_`), an app, the repository or a log.
- Searching needs no key. For a page of another origin, requests go through the backend of this project if it has one; all users then share the limit of 1,200 requests a minute, so mention it in your summary. Otherwise the administrator adds the origin to `GEOSEARCH_ALLOWED_ORIGINS`. Do not weaken CORS or TLS checks.
- Do not log what users type together with who they are, also not in access logs.

## Done when

1. Typing `tran phu` sends one request after the pause, not one per key.
2. A slow answer to an older text never replaces a newer one.
3. Own and VietMap results are both shown and can be chosen, also when `point` is `null`.
4. No result, a failed request, 429, and a 200 with `vietmap_error` each behave as described.
5. On a web page, the field works with the keyboard only.
6. No key is in client code: search the source and the build output.
7. Automated tests cover 1 to 4 with a fake server, with the test tools of the project or those built into its platform. Existing tests, linters and builds pass.

Finish with a short summary: files changed, configuration to set, assumptions, and what you could not verify.
