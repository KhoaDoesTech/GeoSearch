# GeoSearch

[![CI](https://github.com/KhoaDoesTech/GeoSearch/actions/workflows/ci.yml/badge.svg)](https://github.com/KhoaDoesTech/GeoSearch/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/KhoaDoesTech/GeoSearch)](https://github.com/KhoaDoesTech/GeoSearch/releases/latest)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

GeoSearch is a search server for addresses and places in Vietnam. It searches **your own places** and those of
**VietMap** while a user types, and returns both in one ranked list. It has a web page to use at once and a REST API for
your own applications.

![Your own places in green and places of VietMap in blue, in one ranked list](docs/src/images/page-results.png)

- **Made for Vietnamese.** It understands text without accents, unfinished and joined words (`nhathuoc`), small typing
  errors, short forms (`q5`, `tphcm`), and addresses from before and after the merger of July 2025.
- **Your data, all columns.** Load Excel, CSV, JSON or PostgreSQL. Every result returns the complete row.
- **Simple to run.** One program on your own computer. It starts without a database, a key or any setting.
- **Ready for production.** Admin key, request limits, health checks, metrics and JSON logs.

**On this page:**
[Run it](#run-it) ·
[First search](#first-search) ·
[Your own data](#your-own-data) ·
[VietMap results](#results-of-vietmap) ·
[Settings](#settings) ·
[Phones](#open-it-on-a-phone) ·
[API](#api) ·
[Problems](#if-something-does-not-work) ·
[Documentation](#documentation) ·
[Development](#development)

## Run it

There are three ways. All of them give you the same web page and the same API, so choose one:

| Way | Choose it to | You need |
| --- | --- | --- |
| [1. Source code](#way-1-source-code) | Try GeoSearch, or change its code. **Start here if you are not sure** | Git, Java 21, Node.js |
| [2. Download](#way-2-download) | Use GeoSearch on a computer or server without building it | Nothing, Java is included |
| [3. Docker](#way-3-docker) | Run it in a container, for example on a Linux server | Docker |

### Way 1: Source code

**Step 1. Install the tools.** You need [Git](https://git-scm.com/downloads),
[Java 21 (JDK)](https://adoptium.net/temurin/releases/?version=21) and [Node.js](https://nodejs.org/en/download) 22.12 or
newer. Use the links, or one of these commands:

```powershell
# Windows, in PowerShell
winget install Git.Git EclipseAdoptium.Temurin.21.JDK OpenJS.NodeJS.LTS
```

```bash
# macOS, with Homebrew
brew install git node
brew install --cask temurin@21
```

Then **open a new terminal** and check that each command prints a version:

```bash
git --version
java --version      # 21 or newer
node --version      # v22.12 or newer
```

**Step 2. Get the code.**

```bash
git clone https://github.com/KhoaDoesTech/GeoSearch.git
cd GeoSearch
```

**Step 3. Start it.** One command starts the server and the web page together:

```powershell
# Windows
powershell -ExecutionPolicy Bypass -File start.ps1
```

```bash
# Linux, macOS
./start.sh
```

The first start downloads the libraries and takes a few minutes. Wait for this line:

```text
Ready. Web page: http://localhost:5173, API docs: http://localhost:8080/scalar. Ctrl+C stops both.
```

**Step 4. Open the web page:** <http://localhost:5173>. Keep the terminal open, because closing it or pressing `Ctrl+C`
stops GeoSearch. Next time you only need step 3.

Continue with your [first search](#first-search).

### Way 2: Download

**Step 1. Download one file.** Open the page of the **[latest release](https://github.com/KhoaDoesTech/GeoSearch/releases/latest)**. You also find it on the
right side of the GitHub page, under **Releases**. Scroll down to **Assets** and click the file for your system:

| Your system | File |
| --- | --- |
| Windows 10 or 11, Windows Server 2019 or newer | `geosearch-<version>-windows-x64.zip` |
| macOS, Apple silicon (M1 or newer) | `geosearch-<version>-macos-arm64.tar.gz` |
| macOS, Intel | `geosearch-<version>-macos-x64.tar.gz` |
| Linux, x86 | `geosearch-<version>-linux-x64.tar.gz` |
| Linux, ARM | `geosearch-<version>-linux-arm64.tar.gz` |

This one file has everything: the server, the web page, Java, samples and the documentation. You do not need the others.

**Step 2. Unpack it.**

- **Windows:** right-click the file, choose **Extract All** and enter `C:\GeoSearch`. The path must have English letters only.
- **macOS, Linux:** `tar -xzf geosearch-<version>-<system>.tar.gz`

**Step 3. Start it.** Open the unpacked folder:

- **Windows:** double-click `geosearch.cmd`. If Windows warns about an unknown program, choose **More info**, then
  **Run anyway**.
- **macOS, Linux:** run `./geosearch.sh` in a terminal. If macOS blocks it, [allow it once](https://support.apple.com/en-us/102445).

**Step 4. Open the web page:** <http://localhost:8080>. Keep the window of GeoSearch open, because closing it stops
GeoSearch.

What is in the folder:

```text
geosearch.cmd or geosearch.sh   starts GeoSearch
import/                         your data files, and samples to try in import/samples
data/                           places that were added on the web page, appears by itself
.env.example                    all settings, explained
docs/                           the documentation as PDF
```

Continue with your [first search](#first-search).

<details>
<summary>What are the other files of a release?</summary>

| File | For |
| --- | --- |
| `geosearch-<version>.jar` | Any system that has Java 21: `java -jar geosearch-<version>.jar` |
| `geosearch-server-<version>.jar` | The server without the web page, when you build your own |
| `geosearch-web-<version>.zip` | The web page alone, to put on a web server such as Nginx. It does not work without the server |
| `docker-compose.yml` | [Docker](#way-3-docker) without the source code |
| `openapi.json`, `geosearch.postman_collection.json` | The description of the API, for tools and Postman |
| `SHA256SUMS` | Checksums, to verify a download |

</details>

### Way 3: Docker

**Step 1.** Install [Docker Desktop](https://docs.docker.com/get-started/get-docker/), or Docker Engine on a server, and start it.

**Step 2.** Get the code, build it and start it. Docker brings Java and Node.js itself:

```bash
git clone https://github.com/KhoaDoesTech/GeoSearch.git
cd GeoSearch
docker compose up -d --build
```

**Step 3.** Open the web page: <http://localhost:8080>.

| To | Run |
| --- | --- |
| See the messages | `docker compose logs -f` |
| Stop it, and keep the data | `docker compose down` |
| Start it again | `docker compose up -d` |

On a server you do not need the source code. Put the `docker-compose.yml` of the [latest release](https://github.com/KhoaDoesTech/GeoSearch/releases/latest) into
an empty folder and run `docker compose up -d` there. It uses the image `ghcr.io/khoadoestech/geosearch`.

Continue with your [first search](#first-search).

## First search

A new server has no places. Load the sample with 100 made-up places first.

**1. Load the sample.** On the web page, press **Nạp file** and choose `places-basic.xlsx`:

| You used | The file is in |
| --- | --- |
| Source code or Docker | `backend/import/samples` |
| Download | `import/samples` |

![The start page of a new server, with the button to load a file](docs/src/images/page-start.png)

**2. Search.** The page answers **Đã thêm 100. Hiện có 100 địa điểm.** Type `tran phu` into the field and press Enter.
Places of your own appear in green. Click one to see its details.

**3. Try the API.** This is what your own application calls. In PowerShell, write `curl.exe` instead of `curl`:

```bash
curl "http://localhost:8080/api/v1/autocomplete?text=tran+phu&limit=5"
```

<details>
<summary>The answer, shortened to its first result</summary>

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

</details>

## Your own data

Prepare a table in Excel, CSV or JSON with these columns and load it like the sample:

| Id | Name | Address | Point | Phone |
| --- | --- | --- | --- | --- |
| HM-00001 | Nhà Thuốc Hoa Mai | 197 Trần Phú, Phường 4, Quận 5, TP.HCM | 10.757,106.676 | 028 0000 1234 |

- `Id`, `Name` and `Point` are required. `Point` is latitude and longitude in one cell: `lat,lng`.
- `Address` is recommended. All other columns, such as `Phone`, are yours and come back with every result.
- **Tải file mẫu** on the web page gives you a small table to fill in.

**What happens when GeoSearch stops?** Searching always runs in memory (RAM), which makes it fast. So that nothing is lost,
places that you load on the page or through the API are also saved in the file `places.json` in the folder `data`
(`backend/data` in the source code, a volume in Docker), and read again at the next start.

| You want | Do this |
| --- | --- |
| Keep the data | Nothing, this is the default |
| Start empty once | Stop GeoSearch, delete `data/places.json`, start it again. With Docker: `docker compose down -v` |
| Never save, memory only | Write `GEOSEARCH_DATA_DIR=` with nothing behind it into `.env`. This does not work with Docker |

Instead of loading a file on the page, you can put it into the folder `import` (`backend/import` in the source code) and
start GeoSearch again. For PostgreSQL and all rules, see chapter 3 of the [documentation](docs/GeoSearch-Documentation.pdf).

## Results of VietMap

GeoSearch works without VietMap. To add its results, you need a key of your own. There is a
[free quota](https://maps.vietmap.vn/web#pricingSection).

1. Register at <https://maps.vietmap.vn/console-v2/register> and confirm the e-mail.
2. A second e-mail brings two keys. Copy the one named **Services**, not **Tilemap**.
3. Write it into the file `.env`, as [Settings](#settings) explains:

   ```ini
   VIETMAP_API_KEY=your-services-key
   ```

4. Start GeoSearch again. Results of VietMap now appear in blue.

The [instructions of VietMap](https://maps.vietmap.vn/docs/map-api/console/register-api-key/) show the registration in pictures.

## Settings

All settings are optional. They are in a file named `.env`:

1. Go to the main folder: the one with `start.ps1` and `docker-compose.yml`, or with `geosearch.cmd` in the download.
2. Copy [`.env.example`](.env.example) to `.env`: `Copy-Item .env.example .env` in PowerShell, `cp .env.example .env` elsewhere.
3. Open `.env` in a text editor, remove the `#` in front of a setting and change its value.
4. Start GeoSearch again. With Docker, run `docker compose up -d`.

These matter most. The file explains all others:

| Setting | For |
| --- | --- |
| `VIETMAP_API_KEY` | Results of VietMap |
| `GEOSEARCH_ADMIN_KEY` | Only those who know the key can change the data |
| `GEOSEARCH_PORT` | Another port than 8080 |
| `GEOSEARCH_DATABASE_URL` | Places in your PostgreSQL |
| `GEOSEARCH_ALLOWED_ORIGINS` | Web pages on another address that call the API |

> [!IMPORTANT]
> Set `GEOSEARCH_ADMIN_KEY` before other devices can reach the server. Without it, everyone who can reach the server can
> change its data. See [SECURITY.md](SECURITY.md).

## Open it on a phone

`localhost` only works on the computer that runs GeoSearch. For an iPhone, an Android phone or another computer in the
same network, use way 2 or 3 and then:

1. Set `GEOSEARCH_ADMIN_KEY` and start GeoSearch again.
2. Find the address of your computer: `ipconfig` on Windows, `hostname -I` on Linux, `ipconfig getifaddr en0` on macOS.
3. Open it on the phone with the port, for example `http://192.168.1.20:8080`. If the page does not open, the firewall of
   the computer has to accept port 8080.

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

## If something does not work

| What you see | What to do |
| --- | --- |
| `Java 21 is needed` or `Node.js 22.12 or newer is needed` | Install it as in [way 1](#way-1-source-code), then open a **new** terminal |
| `Port 8080 is in use` or `Port 8080 was already in use` | Another program uses it, perhaps a second GeoSearch. Stop it, or set `GEOSEARCH_PORT=8081` in `.env` |
| `start.ps1 cannot be loaded because running scripts is disabled` | Use the complete command: `powershell -ExecutionPolicy Bypass -File start.ps1` |
| The page opens, but finds nothing | No places are loaded yet, see [First search](#first-search) |
| No results of VietMap | Check that `.env` has the **Services** key, and that you started GeoSearch again |
| Docker: `cannot connect to the Docker daemon` | Start Docker Desktop and wait until it is running |
| Rows of your file are missing | The page lists them with the reason under **dòng bị bỏ qua** |

The download can also check itself: `geosearch.cmd check` on Windows, `./geosearch.sh check` on Linux and macOS. It names
what is wrong and how to fix it. Chapter 6 of the [documentation](docs/GeoSearch-Documentation.pdf) has all commands. If
this does not help, open an [issue](https://github.com/KhoaDoesTech/GeoSearch/issues/new/choose).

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

[Way 1](#way-1-source-code) is also the way to change the code. After a change of the web page, the browser shows it at
once. After a change of the server, stop with `Ctrl+C` and start again. With Docker, `start.ps1 -Database` or
`./start.sh --database` also starts a PostgreSQL with sample places.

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
