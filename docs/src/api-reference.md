# API reference

All paths start with the address of your server and `/api/v1`, for example <http://localhost:8080/api/v1/info>. The chapter [Integration](integration-guide.md) shows how to use them in an application.

<!-- cols: 42 42 16 -->

| Request | Purpose | Admin key |
|---|---|---|
| `GET /autocomplete` | Search, for applications | No |
| `GET /search` | The same search with scores, for tuning | No |
| `GET /search/weights` | The weights of the server | No |
| `GET /info` | Version and setup of the server | No |
| `GET /dataset` | Status of your places | No |
| `GET /dataset/places/{id}`, `GET /dataset/places?id=` | One of your places | No |
| `POST /dataset/places` | Add or update places | Yes |
| `PUT /dataset` | Replace all places | Yes |
| `DELETE /dataset/places/{id}` | Delete one place | Yes |
| `DELETE /dataset/places?id=…` | Delete several places | Yes |
| `DELETE /dataset?confirm=true` | Delete all places | Yes |
| `POST /dataset/sync` | Read import folder and database again | Yes |

A running server describes itself. The administrator can switch both addresses off:

<!-- cols: 42 58 -->

| Address | Content |
|---|---|
| <http://localhost:8080/scalar> | Page to try every request in the browser |
| <http://localhost:8080/openapi> | OpenAPI 3.1 description, also in each release as `openapi.json` |

## Conventions

![Each request passes these checks from left to right, with the status codes of a refusal below](images/request-checks.svg)

- **Requests:** parameters are encoded as UTF-8. Empty ones count as not sent, except `text` and `id`, and unknown ones are ignored. Their names are case-sensitive, fixed values such as `dataset` are not.
- **Positions** are `latitude,longitude` in decimal degrees, for example `10.7769,106.7009`.
- **Answers** are JSON. Every field is always present. Without a value it is `null`, or `[]` for a list. Times are in UTC as ISO 8601, distances in kilometres.
- **Length:** the URL can have about 8 KB. A longer one is refused with 414.

### Authentication

Requests with `GET` need no key. All others need the admin key when the server has one, in the header `X-API-Key: <admin key>` or `Authorization: Bearer <admin key>`.

> [!WARNING]
> Without an admin key on the server, everyone who can reach it can change data. Only changes from the page of a foreign site in a browser are refused, with 403.

### Request limits

By default a client address can send 1,200 reading requests and 60 changes per minute, counted separately. The allowance refills steadily and can be spent at once. Requests with a wrong key count too. Above it the answer is 429 with the header `Retry-After`. Both numbers are [settings](configuration-reference.md#request-limits).

### Headers

<!-- cols: 27 13 60 -->

| Header | In | Meaning |
|---|---|---|
| `X-Request-Id` | Both | Id of the request in the log of the server. Send your own, up to 64 letters, digits, `.`, `_` or `-`, or get a new one |
| `X-RateLimit-Limit` | Answer | Requests allowed per minute |
| `X-RateLimit-Remaining` | Answer | Requests left at this moment |
| `Retry-After` | Answer | Seconds to wait. Only with 429 |

Pages on an allowed origin can send and read all these headers. Answers must not be cached (`Cache-Control: no-store`).

## Search

### GET /autocomplete

The hybrid search: searches your places and VietMap at the same time, joins duplicates and returns one list in the order to show. It takes the [search parameters](#search-parameters).

<!-- cols: 20 80 -->

| Field | Meaning |
|---|---|
| `query` | The text that was searched |
| `results` | The [places](#fields-of-a-place) |
| `total` | `dataset` and `vietmap`: results of each source before the list was cut to `limit`. A place of both counts for `dataset`. For very common words, `dataset` counts only the best candidates |
| `dataset_error` | Why your places are missing, for example while they are not loaded, or `null` |
| `vietmap_error` | Why results of VietMap are missing, or `null` |

The status is 200 also when one source or both have failed, so read the error fields. A server without a VietMap key answers with `VietMap is not configured on the server.` unless you send `sources=dataset` or a text of one letter, because VietMap is asked from 2 characters on. Your places are found from the first one on. After an outage VietMap is not asked for 10 seconds. The wording of these texts can change.

### Search parameters

`/autocomplete` and `/search` take the same ones. Only `text` is required.

<!-- cols: 21 13 66 -->

| Parameter | Default | Meaning |
|---|---|---|
| `text` | | What the user typed, up to 200 characters. Your places are found with or without accents, capitals and [short forms](data-guide.md#short-forms-and-synonyms). VietMap gets the text as it was typed. Empty text gives an empty list |
| `focus` | | Position of the user or the centre of the map, as `lat,lng`. In Vietnam, `lng,lat` is understood too. Nearer places rank higher, and `distance` is filled in |
| `limit` | `20` | Length of the list, 1 to 100 |
| `display_type` | `3` | Form of the addresses: `1` with the units after the merger of July 2025, `2` before it, `3` your places as in your data and VietMap in the form of the typed text. `5` is `1` with the old form in `data_old`, `6` is `2` with the new form in `data_new` |
| `sources` | Both | `dataset`, `vietmap`, or both separated by a comma |
| `priority` | | `dataset` or `vietmap`: the favoured source |
| `priority_mode` | `top` | `top`: the favoured source comes first. `tie`: only between equal scores. Your place that VietMap has too counts for both |
| `cityId`, `distId`, `wardId` | | VietMap ids. Places elsewhere are left out. Your places without a known area stay, with a lower score |
| `admin_new` | Detected | `true`: these ids are from after the merger, `false`: from before. Set it when you know it, because some ids changed their meaning |
| `circle_center`, `circle_radius` | | Only places inside this circle. Radius in metres, 1 to 2,000,000. Send both |
| `layers` | All | One or more of `POI`, `ADDRESS`, `STREET`, `VILLAGE`, `WARD`, `DIST`, `CITY`. Your places are `POI` |
| `cats` | All | Ids of VietMap categories, up to 100 characters. Your places are not affected |

When both sources have enough good matches, each keeps a quarter of the list, rounded down: 2 of 10 results, and none with a `limit` below 4.

### Fields of a place

![One place of your own in the answer](images/place-anatomy.svg)

<!-- cols: 20 17 63 -->

| Field | Type | Meaning |
|---|---|---|
| `source` | text | `dataset` or `vietmap` |
| `ref_id` | text, `null` | Id of the place in its `source`. `dataset`: the id in your data, to [read the place](#read-a-place). `vietmap`: the id for the Place API of VietMap, to pass on unchanged |
| `name`, `address` | text | `address` is empty when unknown |
| `display` | text | Both in one line, for the user |
| `distance` | number, `null` | Kilometres from `focus`, `null` without it. For a result of VietMap as VietMap returns it, which is up to 9% more than the real distance from east to west |
| `point` | text, `null` | Position of your place. `null` for VietMap |
| `boundaries` | list | Units of the address, the smallest first: `type` (`0` province, `1` district, `2` ward), `id`, `name`, `prefix`, `full_name`. Empty when the area is not certain |
| `categories` | list of texts | From VietMap |
| `entry_points` | list | Entrances of large places, from VietMap: `ref_id` (or `null`) and `name` |
| `data_old`, `data_new` | object, `null` | The other address form for `display_type` `5` or `6`: the fields `ref_id`, `distance`, `name`, `address`, `display`, `boundaries`, `categories` and `entry_points`. `null` when it is not certain. For a place of both sources whose address in your data names no area, it is the entry of VietMap |

Your other columns are not in the list, which keeps it small. [Read a place](#read-a-place) returns them.

### GET /search

Returns the same list as `/autocomplete` and shows how it was ranked. It also takes these weights. Without them, those of the server are used, which `GET /search/weights` returns.

<!-- cols: 24 12 64 -->

| Parameter | Default | Importance of |
|---|---|---|
| `text_weight` | `0.4` | Words of the query that were found. Above 0, up to 1,000 |
| `phrase_weight` | `0.3` | Words that stand together and in order. 0 to 1,000 |
| `distance_weight` | `0.5` | Closeness to `focus`, half of it for a `partial` match. 0 to 1,000 |
| `region_weight` | `0.2` | Lying in the wanted area. 0 to 1,000 |
| `exact_weight` | `0.2` | A query that is the whole name. 0 to 1,000 |
| `half_distance_km` | `10` | Kilometres at which closeness is worth one half. Above 0, up to 100,000 |

The answer also has the `weights` that were used, and each place has:

<!-- cols: 14 86 -->

| Field | Meaning |
|---|---|
| `match` | `exact`: the query is the whole name, with or without a start that many names share, or name and address. `name`: all words are in the name, or the query is a house number and street of the address, as in `12 lê lợi`. `full`: in name or address, where the kind of a business, such as `nhà thuốc`, and the word `đường` may be missing. `partial`: words are missing or were corrected |
| `score` | 0 to 1. Your places are ordered by `match`, with `exact` and `name` together, and then by `score`. Results of VietMap keep the order of VietMap, so their scores can go up and down, and a place of yours that VietMap returned too never comes later than VietMap had it |
| `signals` | `text`, `phrase`, `distance`, `region` and `exact`, each 0 to 1, or `null` when it does not count |

[Architecture](architecture.md#scoring) explains the formula with an example.

## Server information

`GET /info` tells a client what this server offers:

```json title="GET /api/v1/info"
{
  "version": "{{version}}",
  "vietmap_enabled": true,
  "admin_key_required": true,
  "api_docs_enabled": true
}
```

`vietmap_enabled` means that a key is set, not that it is valid. For monitoring, <http://localhost:8080/actuator/health/readiness> answers with 200 when searches work and with 503 otherwise.

## Your places

### Read a place

`GET /dataset/places/{id}` returns every column of one place, always as text and with the names of your data. The answer is a list, because a place with several names has one row for each of them:

```json title="GET /api/v1/dataset/places/SHOP-1"
[
  {
    "Id": "SHOP-1",
    "Name": "Cửa Hàng Trần Phú",
    "Address": "197 Trần Phú, Phường 4, Quận 5, TP.HCM",
    "Point": "10.757,106.676",
    "Phone": "028 0000 1234"
  }
]
```

The values are written as in your data, so `Point` can also have brackets or a decimal comma. For calculations take `point` of a search result, which always is `lat,lng`.

It needs no key, and answers with 404 when there is no such place. For an id with `/`, `\`, `;` or `%`, which cannot be part of a path, use `GET /dataset/places?id=`.

### Send places

`POST /dataset/places` adds the sent places and replaces those with the same `Id`. `PUT /dataset` makes your places equal to the sent ones and removes all others, whoever added them. Places of the import folder always stay.

<!-- cols: 26 74 -->

| Content type | Body |
|---|---|
| `application/json` | A JSON array of objects, encoded as UTF-8 |
| `multipart/form-data` | One part named `file` with an `.xlsx`, `.csv` or `.json` file |

The objects look like those in [Read a place](#read-a-place). `Id`, `Name` and `Point`, or `Lat` and `Lng`, are required. All other columns are kept too. The [rules](data-guide.md#columns) are the same as for files. Without a database a place is replaced as a whole. With a database, columns of the table that were not sent keep their value, but those in its column `payload` are replaced together, and a place with several names is written anew. So always send every column.

> [!IMPORTANT]
> With a database, `PUT` deletes rows only with the parameter `delete_missing=true`. Without it, a request that would delete rows is refused with 409 and `DELETIONS_NOT_CONFIRMED`.

### Delete places

`DELETE /dataset/places/{id}` answers with 204, or with 404 when there is no such place. `DELETE /dataset/places` with `?id=SHOP-1&id=SHOP-2` ignores unknown ids and takes up to 1,000, as far as the URL allows. With 200 at a time you are on the safe side. Use this form for an id with `/`, `\`, `;` or `%`, which cannot be part of a path.

A place of the import folder cannot be deleted here. The request is refused with 409 and `DATASET_READ_ONLY`, and nothing is deleted. A place that you added with the `Id` of one in the folder can be deleted. Then the one of the folder is found again.

`DELETE /dataset?confirm=true` deletes all places, with a database all rows of the table. After that only VietMap is searched. Without `confirm=true` it is refused with 409 and `DELETIONS_NOT_CONFIRMED`. Places of the import folder stay and are counted in `places` of the answer.

### Read the sources again

`POST /dataset/sync` applies what was changed in the import folder or the database outside GeoSearch. It has no body. A file that cannot be read keeps its last content and is reported as row 0. With several servers, call it on each one.

### Answer to a change

All changes except the deletion of one place return this answer when the new data is searched:

```json title="One place was added, one row had no name"
{
  "places": 109,
  "added": 1,
  "replaced": 0,
  "removed": 0,
  "skipped": 1,
  "skipped_rows": [{ "row": 2, "reason": "Name is empty" }],
  "updated_at": "2026-12-22T10:24:46.045041100Z"
}
```

- All numbers count rows. A place with two names has two rows. `places` are the rows that are searched now. A place that was sent again without a difference is not counted.
- `skipped_rows` lists the first 100 rows that could not be used. `row` is the number that a spreadsheet shows, or the position in a JSON array from 1. All other rows were taken.
- `updated_at` is the last change, `null` before the first one.
- Changes are applied one after the other. A change that fails leaves everything as it was.
- When the connection breaks while the data is still being sent, nothing changes. Once the server has all of it, it finishes the change without you, and `GET /dataset` shows the result.

### Status of your data

`GET /dataset` returns the status:

<!-- cols: 24 76 -->

| Field | Meaning |
|---|---|
| `places`, `updated_at` | As in the answer to a change |
| `storage` | Where changes are kept: a file on the `server`, the `database`, or only in `memory` until the server stops |
| `has_source` | There is an import folder or a database, so that `sync` can be used |
| `files` | Files that were read from the import folder |
| `synced_at` | When the sources were last read, `null` without sources |
| `sync_error` | Why the last read failed, or that the places saved on the server are damaged. `null` when all is well |
| `skipped_rows` | Number of rows that could not be used then |
| `max_file_size` | Largest upload in bytes |

## Errors

```json title="application/problem+json, RFC 9457"
{
  "title": "Bad Request",
  "status": 400,
  "detail": "limit must be a whole number from 1 to 100",
  "code": "INVALID_PARAMETER",
  "parameter": "limit",
  "request_id": "d60c46c5-fd77-4630-9c80-77afcf497bb6"
}
```

`code` is for programs, `detail` for developers, and its wording can change. `parameter` is only there when a single parameter is wrong. [When something fails](integration-guide.md#when-something-fails) shows which errors are worth a new attempt.

## Error codes

<!-- cols: 31 9 60 -->

| Code | Status | Cause and remedy |
|---|---|---|
| `INVALID_PARAMETER` | 400 | A parameter is missing or wrong. `detail` says what is allowed |
| `INVALID_REQUEST` | 400, 408 | The query or the path cannot be read, the body or a `.json` file is not a JSON array in UTF-8, or the part `file` is missing. `detail` says which. With 408, the request did not arrive completely: send it again |
| `INVALID_FILE` | 400 | The `.xlsx` or `.csv` file is damaged, has a password, a wrong quote or another format |
| `UNSUPPORTED_API_VERSION` | 400 | The path has another version than `v1` |
| `UNAUTHORIZED` | 401 | The admin key is missing or wrong |
| `FORBIDDEN` | 403 | A page of another site sent a change |
| `NOT_FOUND` | 404 | The place or the path does not exist |
| `METHOD_NOT_ALLOWED` | 405 | The header `Allow` lists the right methods |
| `NOT_ACCEPTABLE` | 406 | The header `Accept` does not allow JSON |
| `DATASET_READ_ONLY` | 409 | The place comes from the import folder, or the database user may not write |
| `DELETIONS_NOT_CONFIRMED` | 409 | The request would delete places. Add `delete_missing=true` to `PUT`, or `confirm=true` to `DELETE /dataset`, if that is wanted |
| `NO_DATA_SOURCE` | 409 | `sync` without an import folder and a database |
| `PAYLOAD_TOO_LARGE` | 413 | Split the data, or give the server more [memory](installation-guide.md#requirements) |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | The body is neither JSON nor a file in a form |
| `INVALID_DATA` | 422 | A column is missing or there twice, a value is a list or an object, no row can be used, the database refuses the data, or there are too many columns. `detail` says which |
| `DATA_TOO_LARGE` | 422 | The server has too little memory for these places |
| `RATE_LIMITED` | 429 | Wait for the seconds in `Retry-After` |
| `INTERNAL_ERROR` | 500 | Unexpected. Give the `request_id` to the administrator |
| `SOURCE_UNAVAILABLE` | 502 | The database, the import files or the data folder cannot be used, or the disk is full. `detail` says why. Nothing was changed. Try again later, or see [Troubleshooting](deployment-guide.md#troubleshooting) |

Some errors are not JSON: 403 with the text `Invalid CORS request` for an origin that is not allowed, 400 and 414 in HTML for a URL that is too long or has characters that must be encoded, and whatever a reverse proxy sends.

## Limits and compatibility

<!-- cols: 34 66 -->

| Limit | Value |
|---|---|
| Length of `text` | 200 characters |
| Results of one search | 100, of these 10 from VietMap |
| Size of a file or JSON body | The memory of the server, `max_file_size` in its [status](#status-of-your-data) |
| Number of places | As many as fit into the [memory](installation-guide.md#requirements) |
| Columns | 16,384, as in Excel |

Within `v1`, a new version of GeoSearch can add endpoints, optional parameters, fields and error codes, and it can improve the ranking. So ignore fields that you do not know, treat an unknown `code` by its status, and do not test for an exact order of results. Removing or renaming a field needs a new version in the path. As long as the product version starts with `0.`, read the release notes before an update.
