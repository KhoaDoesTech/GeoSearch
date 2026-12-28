# Integration

Your application sends what the user typed and gets **your places** and those of **VietMap**, already merged into one ranked list, as JSON. Any language that can send an HTTP request can use it.

![A page can call GeoSearch through your backend or directly](images/integration-paths.svg)

- **Through your backend:** the usual way. Choose it when users sign in or your places are not public.
- **Directly:** the shortest way for public places. A page needs [permission for its origin](#calls-from-a-browser), an [app](#apps-for-ios-and-android) needs HTTPS.

Data is only ever changed from a server, because that needs the admin key.

> [!TIP]
> An AI coding assistant can do the integration. [prompt.md]({{repository}}/blob/main/frontend/src/features/integrate/prompt.md) is a complete task for it: fill in the blanks at the top and paste the whole text. Never add a key. Review the changes like those of a colleague, with the list [Before you go live](#before-you-go-live).

## First request

You need the address of a running server. To start one on your computer in a few minutes, [choose the way for your system](installation-guide.md#choose-a-way). The examples use the sample `places-basic.xlsx`.

A search is one address, which you can also open in the browser. `text` is what the user typed, `focus` is where the user is:

```bash title="Search for “tran phu” near a position, at most 5 results"
curl "http://localhost:8080/api/v1/autocomplete?text=tran+phu&focus=10.7769,106.7009&limit=5"
```

In PowerShell, write `curl.exe` instead of `curl`, here and in all examples, and a command of several lines in one line without the `\`.

![Two results as a user sees them, and the fields they come from](images/result-shown.svg)

Other columns of your file, such as opening hours, are not in the results. [Read the place](api-reference.md#read-a-place) by its `ref_id` to get them.

Use `/autocomplete` for suggestions and for the list after Enter. `/search` returns the same list with scores and is meant for tuning. These parameters matter most, the [API reference](api-reference.md#search-parameters) has all of them:

<!-- cols: 20 80 -->

| Parameter | Recommendation |
|---|---|
| `text` | As typed, with or without accents |
| `focus` | Position of the user or centre of the map. It improves the results more than anything else |
| `limit` | 5 to 10 for suggestions, 20 to 50 for a page of results |
| `sources` | `dataset` to choose only among your places, or when `GET /api/v1/info` says that VietMap is not enabled |

## Code for your language

| You want | Where it is |
|---|---|
| To try a request, and copy it for `curl`, JavaScript, Python, Java, C#, Go, PHP and others | <http://localhost:8080/scalar> on your server |
| The code of a search that you tried on the page | **Tích hợp** on the [web page](user-guide.md#for-developers) |
| A client with types, made by OpenAPI Generator or a similar tool | <http://localhost:8080/openapi>, or `openapi.json` of a release |

## Search while the user types

![Only the last text is searched, and the old list stays until the new one is there](images/typing.svg)

| Rule | Reason |
|---|---|
| Wait 200 ms after the last key, start at 2 characters | Fewer requests, less VietMap quota |
| Cancel the previous request and drop its answer | Answers can arrive in another order |
| Keep the old list while loading, stop after 5 seconds | No flicker, no endless waiting |
| Search during composition, but ignore Enter and arrow keys while `event.isComposing` is true | Vietnamese keyboards compose words over several keys |
| Do not search again after a choice | The field then holds the chosen place |

- **Five states** need a look of their own: nothing typed, loading, results, nothing found, failed. When only one source has failed, show the results of the other and keep the text of the error in the log.
- **Without a VietMap key**, send `sources=dataset`. Otherwise every search without a hit has the text of `vietmap_error` and looks like a failure.
- **Keyboard and screen readers:** use the combobox of your component library or the [combobox pattern](https://www.w3.org/WAI/ARIA/apg/patterns/combobox/) of WAI-ARIA. Switch off the filter of the library, because GeoSearch also finds `nhathuoc` for "Nhà Thuốc".

## Use the chosen place

| | Your place | VietMap |
|---|---|---|
| `source` | `dataset` | `vietmap` |
| Save | `ref_id`, your id | `ref_id`, unchanged |
| Position | `point`, latitude first | Not included, see below |
| Your other columns | [Read the place](api-reference.md#read-a-place) by its `ref_id`, once it is chosen | None |

Also save `display`, so that an order stays readable when the place is renamed later. A place is identified by `source` and `ref_id` together.

**Position of a VietMap result.** Only when you need it and after the user has chosen, your server calls the Place API v4 of VietMap with your VietMap key and the `ref_id` as the parameter `refid`. The answer has `lat` and `lng`. Each call counts towards your quota. See the [documentation of VietMap](https://maps.vietmap.vn/docs/map-api/place-v4/).

**Old and new addresses.** In July 2025 provinces were merged and districts abolished. Users find a place by both forms, and `display_type` decides which one they see:

| `display_type` | The same place |
|---|---|
| `1` | 197 Trần Phú, Phường Chợ Quán, Thành phố Hồ Chí Minh |
| `2` | 197 Trần Phú, Phường 4, Quận 5, Thành phố Hồ Chí Minh |
| `3`, the default | Your places as in your data, VietMap in the form of the typed text |

## Calls from a browser

A page on another origin may only read the answers when the administrator adds the origin to the setting [`GEOSEARCH_ALLOWED_ORIGINS`](configuration-reference.md#security). An origin is the protocol, the host name and the port. Nothing has to be set when your backend calls GeoSearch, or when a reverse proxy serves both under one address. A page on HTTPS can only call GeoSearch on HTTPS.

## Apps for iOS and Android

An app calls the same address as a page and needs no key. The [rules for typing](#search-while-the-user-types) apply here too.

<!-- cols: 26 34 40 -->

| The app runs in | Address of the server | Allow HTTP for the test |
|---|---|---|
| iOS simulator | `http://localhost:8080` | `NSAllowsLocalNetworking` |
| Android emulator | `http://10.0.2.2:8080`, the computer it runs on | Network security configuration |
| A phone in your network | Address of the computer, such as `http://192.168.1.20:8080` | The same. iOS also asks the user for access to the local network |
| The app store | `https://geosearch.example.com` | Not needed, use only HTTPS |

Both systems refuse HTTP without encryption by default. Allow it only for tests:

- **iOS:** in `Info.plist`, set `NSAllowsLocalNetworking` in `NSAppTransportSecurity` to true.
- **Android:** add a network security configuration to the debug build only, which permits cleartext traffic to the address of the server. The published app then does not contain it.

> [!WARNING]
> Never put the admin key or the VietMap key into an app. Everyone who has the app can read them. Changes go through your backend.

## Call it from a server

- **One client for all requests.** It reuses connections.
- **A limit of 5 seconds** for each request, so that a slow answer does not hold up your own.
- **Encode the text** as a part of an address, in UTF-8: `trần phú` becomes `tr%E1%BA%A7n%20ph%C3%BA`.

**A backend for your page.** The page calls your backend, which checks the user and calls GeoSearch. Forward only the parameters that the page needs, and pass on the status and `Retry-After`.

> [!IMPORTANT]
> Never forward the admin key. All users now share the [request limit](api-reference.md#request-limits) of one address: ask the administrator to raise it, and limit each user in your backend.

## Keep your data up to date

![Three ways to send data, which can be combined](images/sending-data.svg)

The chapter [Your data](data-guide.md) has the columns, and the ways without code: import folder and PostgreSQL.

Send a JSON array to `POST /api/v1/dataset/places`. The admin key is only needed when the server has one:

```bash title="Add or update the places of a file"
curl -X POST "http://localhost:8080/api/v1/dataset/places" \
  -H "X-API-Key: $GEOSEARCH_ADMIN_KEY" \
  -H "Content-Type: application/json" \
  --data-binary "@places.json"
```

```json title="places.json: one object for each place, with any other columns"
[
  {
    "Id": "SHOP-1",
    "Name": "Cửa Hàng Trần Phú",
    "Point": "10.757,106.676",
    "Address": "197 Trần Phú, Phường 4, Quận 5, TP.HCM",
    "Phone": "028 0000 1234"
  }
]
```

- **Repeating is safe.** The `Id` decides: a known one is replaced, a new one is added, and the same data again changes nothing. After a timeout or a [broken connection](api-reference.md#answer-to-a-change), simply send the request again.
- **Check `skipped` in the answer.** Status 200 does not mean that every row was taken.
- **Send many places in one request.** The number of changes per minute is limited.
- **Delete what is gone:** `DELETE /api/v1/dataset/places?id=SHOP-1&id=SHOP-2`, at most 200 ids at a time.

### Files from a scheduled job

When the other system writes Excel, CSV or JSON files, one command sends them. It waits when the server is busy and reports a failure by its exit code:

```bash title="Windows: .\geosearch.cmd instead of ./geosearch.sh"
./geosearch.sh import shops.csv
```

`--replace` makes all places equal to the file. Put `./geosearch.sh validate shops.csv &&` in front if nothing should be sent when a row is wrong: `import` alone takes the good rows and skips the others. See [how to call it](command-line-reference.md#call-a-command) on Windows and with Docker.

### Complete list from a program

To make GeoSearch hold exactly the places of your system, send all of them with `PUT /api/v1/dataset`. For example once a night:

- Stop when the export has far fewer places than the last time. It is probably broken, and `PUT` would delete the others.
- Log `skipped_rows` of the answer, so that a person can correct them.
- Use it with one sender only, because `PUT` also removes what others have sent.
- With a database, add `?delete_missing=true` to the address. Otherwise a request that deletes rows is refused with 409.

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
> Reading needs no key: everyone who can reach the server can search and read every column of a place by its id. If your places are not public, let only your backend reach GeoSearch, and do not load columns that users must not see.

- **VietMap quota:** everyone who can search also uses up the quota of your VietMap key. When users do not search directly, let only your backend reach GeoSearch. Otherwise lower [`GEOSEARCH_API_REQUESTS_PER_MINUTE`](configuration-reference.md#request-limits), the limit for each client address.
- **Admin key:** only in programs on a server, from an environment variable or a secret store, and only over HTTPS. A key in a page or an app is public, also in a variable such as `VITE_…` or `NEXT_PUBLIC_…`.
- **Privacy:** what people search for and where they are is personal. GeoSearch does not log it. Check the access logs of your proxy, which often hold complete URLs. The text and the rounded focus are sent to VietMap, unless you use `sources=dataset`.

## Coming from VietMap Autocomplete

GeoSearch takes the parameters of VietMap Autocomplete v4 and returns its fields under the same names. This is different:

| | VietMap Autocomplete v4 | GeoSearch |
|---|---|---|
| Address | `https://maps.vietmap.vn/api/autocomplete/v4` | `/api/v1/autocomplete` on your server |
| Key | `apikey` in every call | None, the server has it |
| Answer | A list | An object with the list in `results` |
| Length of the list | Up to 10 | `limit`, 20 unless you send another one |
| `ref_id` | Id for the Place API | The same when `source` is `vietmap`. When it is `dataset`, it is the id in your data: do not send it to the Place API, the position is in `point` |
| New fields | | `source` and `point`, for [your places](#use-the-chosen-place) |
| Without `focus` | `distance` is `0` | `distance` is `null` |
| Fields that are left out | `is_match_address`, `partner_code` | |

Send the same `display_type` as before. Without your own places, `results` has the places of VietMap with the same content and in the same order.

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
