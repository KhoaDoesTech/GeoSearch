# GeoSearch

[![CI](https://github.com/KhoaDoesTech/GeoSearch/actions/workflows/ci.yml/badge.svg)](https://github.com/KhoaDoesTech/GeoSearch/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/KhoaDoesTech/GeoSearch)](https://github.com/KhoaDoesTech/GeoSearch/releases/latest)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

GeoSearch is a search server for addresses and places. It finds your own places and those of VietMap while a user types,
and returns both in one ranked list.

![Your own places in green and places of VietMap in blue, in one ranked list](docs/src/images/page-results.png)

- **Your data and VietMap together.** One request to a REST API, one list, in the format of VietMap Autocomplete v4.
- **Made for Vietnamese.** It understands text without accents, unfinished and joined words (`nhathuoc`), small typing
  errors, short forms (`q5`, `tphcm`), and addresses from before and after the merger of July 2025.
- **All your columns come back.** Load Excel, CSV, JSON or PostgreSQL. Every result has the complete row in `payload`.
- **Simple to run.** One program on your own machine. It needs no database and no setting to start.
- **Ready for production.** Admin key, request limits, health checks, metrics and JSON logs.

## Quick start

**1. Start the server.** Choose one way:

| On | Do this |
| --- | --- |
| Windows | Unpack the [download](https://github.com/KhoaDoesTech/GeoSearch/releases/latest) into a folder such as `C:\GeoSearch` and start `geosearch.cmd` |
| Linux, macOS | Unpack the [download](https://github.com/KhoaDoesTech/GeoSearch/releases/latest) and run `./geosearch.sh`. If macOS blocks it, [allow it once](https://support.apple.com/en-us/102445) |
| Docker | `docker run -d --name geosearch -p 127.0.0.1:8080:8080 -v geosearch-data:/app/data ghcr.io/khoadoestech/geosearch` |

**2. Load places.** Open <http://localhost:8080>. The server has no places yet, so press **Nạp file** and choose
`import/samples/places-basic.xlsx` from the download, or [get it here](https://github.com/KhoaDoesTech/GeoSearch/raw/main/backend/import/samples/places-basic.xlsx).
It has 100 made-up places with the columns `Id`, `Name`, `Address` and `Point`, where `Point` is `lat,lng`.

**3. Search.** Type `tran phu` on the page, or call the API. In PowerShell, write `curl.exe`:

```bash
curl "http://localhost:8080/api/v1/autocomplete?text=tran+phu&limit=5"
```

The answer, shortened to its first result:

```json
{
  "query": "tran phu",
  "results": [
    {
      "source": "dataset",
      "id": "HM-00018",
      "display": "Quán Cà Phê Ngọc Lan Trần Phú, 238 Âu Cơ, Xã Duyên Hà, Huyện Thanh Trì, Thành phố Hà Nội",
      "point": "21.001088,105.830714",
      "payload": {
        "Id": "HM-00018",
        "Name": "Quán Cà Phê Ngọc Lan Trần Phú",
        "Address": "238 Âu Cơ, Xã Duyên Hà, Huyện Thanh Trì, Thành phố Hà Nội",
        "Point": "21.001088,105.830714"
      }
    }
  ],
  "total": { "dataset": 8, "vietmap": 0 },
  "vietmap_error": "VietMap is not configured on the server."
}
```

Now load your own file in the same way. Chapter 3 of the [documentation](docs/GeoSearch-Documentation.pdf)
explains the columns.

## Get a VietMap key

Results of VietMap need a key of your own. There is a free quota, see [VietMap](https://maps.vietmap.vn/web#pricingSection)
for the current numbers.

1. Register at <https://maps.vietmap.vn/console-v2/register> and confirm the e-mail.
2. A second e-mail brings two keys. Write the **Services** key into the file `.env` beside the program:

   ```ini
   VIETMAP_API_KEY=your-services-key
   ```

3. Start GeoSearch again. `geosearch check --vietmap` tells whether VietMap accepts the key.

With `docker run`, add `-e VIETMAP_API_KEY=your-services-key` instead. More help is in chapter 4 of the
[documentation](docs/GeoSearch-Documentation.pdf) and in the
[instructions of VietMap](https://maps.vietmap.vn/docs/map-api/console/register-api-key/).

## Platforms and downloads

All files are on the page of the [latest release](https://github.com/KhoaDoesTech/GeoSearch/releases/latest).

| To run the server on | Take |
| --- | --- |
| Windows 10, Windows Server 2019 or newer | `geosearch-<version>-windows-x64.zip` |
| Linux, x86 or ARM | `geosearch-<version>-linux-x64.tar.gz` or `…-linux-arm64.tar.gz` |
| macOS, Apple silicon or Intel | `geosearch-<version>-macos-arm64.tar.gz` or `…-macos-x64.tar.gz` |
| Docker, x86 or ARM | `ghcr.io/khoadoestech/geosearch:latest`, or `:server` without the web page |
| Any system with Java 21 | `geosearch-<version>.jar`, or `geosearch-server-<version>.jar` without the web page |

The downloads for Windows, Linux and macOS include Java, so nothing has to be installed.

| To search from | Do this |
| --- | --- |
| A browser, iPhone, iPad or Android | Open the address of the server in your network, such as `http://192.168.1.20:8080` |
| Your own app for iOS or Android | Call the API. Chapter 7 of the [documentation](docs/GeoSearch-Documentation.pdf) has code in Swift and Kotlin |
| Any other language | Call the API, or generate a client from `openapi.json` |

> [!IMPORTANT]
> Set `GEOSEARCH_ADMIN_KEY` before other devices can reach the server. Without it, everyone who can reach the server can
> change its data. See [SECURITY.md](SECURITY.md).

## API

| Method and path | Purpose |
| --- | --- |
| `GET /api/v1/autocomplete?text=` | Search, for applications |
| `GET /api/v1/search?text=` | The same list with scores, to tune the ranking |
| `GET /api/v1/info` | Version and setup of the server |
| `GET /api/v1/dataset` | State of your data |
| `POST /api/v1/dataset/places` | Add or update places |
| `PUT /api/v1/dataset` | Replace all places |
| `GET`, `DELETE /api/v1/dataset/places/{id}` | Read or delete one place |
| `POST /api/v1/dataset/sync` | Read the import folder and the database again |

Try every request in the browser on <http://localhost:8080/scalar>. The OpenAPI description is on
<http://localhost:8080/openapi>. When the server runs elsewhere, use its host and port instead of `localhost:8080`.

Do you work with an AI coding assistant? Give it [this prompt](docs/prompts/integrate-geosearch.md).

## Settings

Copy [`.env.example`](.env.example) to `.env`, change a value and start GeoSearch again. The file explains every setting.
These matter most:

| Setting | For |
| --- | --- |
| `GEOSEARCH_ADMIN_KEY` | Only those who know the key can change the data |
| `VIETMAP_API_KEY` | Results of VietMap |
| `GEOSEARCH_PORT` | Another port than 8080 |
| `GEOSEARCH_DATABASE_URL` | Places in your PostgreSQL |
| `GEOSEARCH_ALLOWED_ORIGINS` | Web pages on another address that call the API |

The command line tool checks the settings and loads data. It is `geosearch.cmd` on Windows, `./geosearch.sh` on Linux and
macOS, and `docker exec geosearch geosearch` with the container from above:

```bash
geosearch check                  # what is wrong, and how to fix it
geosearch validate places.xlsx   # which rows cannot be used, and why
geosearch import places.xlsx     # add or update places of the running server
geosearch status                 # what the server has loaded
```

## Documentation

Everything is in one PDF: **[GeoSearch Documentation](docs/GeoSearch-Documentation.pdf)**. The
[Postman collection](docs/GeoSearch.postman_collection.json) has the requests of the API to try.

| Chapter | For |
| --- | --- |
| 1 About GeoSearch | Everyone: what it does, security and limits |
| 2 Web page | People who use the web page |
| 3 Your data | People who prepare the data |
| 4 Installation and operation | Administrators: install, secure, operate, update |
| 5 Settings, 6 Commands | Administrators: every setting and every command |
| 7 Integration, 8 API reference | Developers who call the API, with code for web, iOS, Android and servers |
| 9 Architecture | Developers who change GeoSearch |
| 10 Delivery and acceptance | Project owners: scope, test results, acceptance |

## Development

With Docker alone, `docker compose up -d --build` builds and starts the server with its page on <http://localhost:8080>.
To change the code you need JDK 21 and Node.js 22.12 or newer. This starts both parts, with the page on
<http://localhost:5173>:

```bash
./start.sh                                                  # Linux, macOS
powershell -ExecutionPolicy Bypass -File start.ps1          # Windows
```

| Path | Content |
| --- | --- |
| [`backend/`](backend) | Server: Java 21, Spring Boot 4, Lucene 10 |
| [`frontend/`](frontend) | Web page: React, TypeScript, Vite |
| [`docs/`](docs/README.md) | Sources of the documentation and how to build it |
| [`load-tests/`](load-tests/README.md) | k6 scripts and measured performance |
| [`packaging/`](packaging) | Downloads, Compose file of a release, Nginx examples |

[CONTRIBUTING.md](CONTRIBUTING.md) explains the tests, branches and pull requests.

## Help, security and license

- **Questions, errors and ideas:** open an [issue](https://github.com/KhoaDoesTech/GeoSearch/issues/new/choose).
- **Security problems:** report them privately, as [SECURITY.md](SECURITY.md) says.
- **Changes:** see [CHANGELOG.md](CHANGELOG.md).
- **License:** [Apache License 2.0](LICENSE). [NOTICE](NOTICE) names the data and trademarks of others. The search of
  VietMap follows the terms of VietMap.

The administrative units come from
[vietmap-company/vietnam_administrative_address](https://github.com/vietmap-company/vietnam_administrative_address). When
you provide a service to third parties, credit them: "Administrative data provided by VietMap".
