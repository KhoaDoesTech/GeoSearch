# GeoSearch

[![CI](https://github.com/KhoaDoesTech/GeoSearch/actions/workflows/ci.yml/badge.svg)](https://github.com/KhoaDoesTech/GeoSearch/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/KhoaDoesTech/GeoSearch)](https://github.com/KhoaDoesTech/GeoSearch/releases/latest)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

**Hybrid autocomplete for places and addresses in Vietnam.** While a user types, GeoSearch searches **your own places** and
**VietMap Autocomplete** at the same time and merges both into **one ranked list**.

VietMap knows the streets, addresses and public places of the whole country, but not your shops, customers or warehouses.
Your own data knows those, but not the addresses around them. With GeoSearch, your application asks one API and gets both.

![Your own places in green and places of VietMap in blue, in one ranked list](docs/src/images/page-results.png)

## How it works

![A search goes to your places and to VietMap at the same time, and comes back as one list](docs/src/images/hybrid.svg)

1. **Search both at once.** Your places are searched in memory while VietMap is still answering.
2. **Score both alike.** VietMap sends no scores. GeoSearch rates the results of both sources by the same rules: the words
   that match, their order, and the distance to the user.
3. **Join duplicates.** A place that both know appears once. It stays yours, with all your columns, and gets the `ref_id`
   of VietMap.
4. **Return one list.** The best match comes first, whichever source it is from. Your application can also ask for one
   source, or put one of them first.

If one source is slow or fails, the other one still answers. So GeoSearch also works with only VietMap, or with only your
own places.

**Also included**

- **Made for Vietnamese.** It finds text without accents, unfinished and joined words (`nhathuoc`), small typing errors,
  short forms (`q5`, `tphcm`), and addresses from before and after the merger of July 2025.
- **Your data, all columns.** It reads Excel, CSV, JSON and PostgreSQL. Every place of yours returns its complete row.
- **Runs on your side.** One program on your own computer or server, with a REST API and a web page. A database is optional.
- **Ready for production.** Admin key, request limits, health checks, metrics and JSON logs.

## Contents

1. [How it works](#how-it-works)
2. [Quick start](#quick-start): from nothing to the first hybrid search
3. [Other ways to install](#other-ways-to-install): download or Docker
4. [Connect VietMap](#connect-vietmap)
5. [Load your own data](#load-your-own-data)
6. [Where your data is kept](#where-your-data-is-kept): file, PostgreSQL or memory, and how to delete it
7. [Settings](#settings)
8. [Commands](#commands)
9. [API](#api)
10. [Open it on a phone](#open-it-on-a-phone)
11. [Troubleshooting](#troubleshooting)
12. [Documentation](#documentation) and [development](#development)

## Quick start

This runs GeoSearch from the source code, on Windows, Linux or macOS. To use it without Git, Java and Node.js, choose
[another way](#other-ways-to-install).

### 1. Install the tools

| Tool | Version | Check it with |
| --- | --- | --- |
| [Git](https://git-scm.com/downloads) | any | `git --version` |
| [Java (JDK)](https://adoptium.net/temurin/releases/?version=21) | 21 or newer | `java --version` |
| [Node.js](https://nodejs.org/en/download) | 22.12 or newer | `node --version` |

Install them from the links, or with one command:

```powershell
# Windows, in PowerShell
winget install Git.Git EclipseAdoptium.Temurin.21.JDK OpenJS.NodeJS.LTS
```

```bash
# macOS, with Homebrew
brew install git node && brew install --cask temurin@21
```

Then **open a new terminal**, because an open one does not see new programs, and run the three checks.

### 2. Get the code

On Windows, choose a folder whose path has English letters only, such as `C:\GeoSearch`. Java does not run in a folder such as
`Tài liệu`.

```bash
git clone https://github.com/KhoaDoesTech/GeoSearch.git
cd GeoSearch
```

All commands below are run in this folder `GeoSearch`.

### 3. Set your VietMap key

[Get a key from VietMap](#connect-vietmap) and copy the template of the settings:

```powershell
# Windows, in PowerShell
Copy-Item .env.example .env
```

```bash
# Linux, macOS
cp .env.example .env
```

Open `.env` in a text editor and write the key behind `VIETMAP_API_KEY=`.

**No key yet?** Skip this step. GeoSearch then searches only your own places, until you add the key and start it again.

### 4. Start the server and the web page

```powershell
# Windows, in PowerShell
powershell -ExecutionPolicy Bypass -File start.ps1
```

```bash
# Linux, macOS
./start.sh
```

The first start downloads the libraries and takes a few minutes. It is ready when you see this line:

```text
Ready. Web page: http://localhost:5173, API docs: http://localhost:8080/scalar. Ctrl+C stops both.
```

Leave this terminal open. Closing it or pressing `Ctrl+C` stops GeoSearch.

### 5. Load the sample

Open <http://localhost:5173>. A new server has no places, so load the sample with 100 made-up ones: press **Nạp file** and
choose `backend/import/samples/places-basic.xlsx`. The page answers **Đã thêm 100. Hiện có 100 địa điểm.**

![The start page of a new server, with the button to load a file](docs/src/images/page-start.png)

### 6. Search both sources

Type `tran phu` into the field and press Enter. Your own places are green, those of VietMap are blue. Click one to see its
details.

Your application gets the same list from the API. `focus` is the position of the user. In PowerShell, write `curl.exe`
instead of `curl`:

```bash
curl "http://localhost:8080/api/v1/autocomplete?text=tran+phu&focus=10.7769,106.7009&limit=3"
```

The answer, shortened to its main fields. The two results of VietMap in it are made up:

```json
{
  "query": "tran phu",
  "results": [
    {
      "source": "vietmap",
      "id": null,
      "ref_id": "vm:STREET:1A2B",
      "display": "Trần Phú, Phường Chợ Quán, Thành phố Hồ Chí Minh",
      "distance": 0.8,
      "point": null,
      "payload": null
    },
    {
      "source": "dataset",
      "id": "HM-00074",
      "ref_id": "vm:POI:3C4D",
      "display": "Siêu Thị Mini Mỹ Hạnh Trần Phú, 319 Điện Biên Phủ, Xã Minh Thạnh, Thành phố Hồ Chí Minh",
      "distance": 7.946,
      "point": "10.718067,106.742185",
      "payload": {
        "Id": "HM-00074",
        "Name": "Siêu Thị Mini Mỹ Hạnh Trần Phú",
        "Address": "319 Điện Biên Phủ, Xã Minh Thạnh, Thành phố Hồ Chí Minh",
        "Point": "10.718067,106.742185"
      }
    },
    {
      "source": "dataset",
      "id": "HM-00066",
      "ref_id": null,
      "display": "Nhà Thuốc Tân Tiến Trần Phú, 368 Phan Đình Phùng, Xã An Phước, Tỉnh Đồng Nai",
      "distance": 24.2375,
      "point": "10.931716,106.857136",
      "payload": { "Id": "HM-00066", "…": "…" }
    }
  ],
  "total": { "dataset": 8, "vietmap": 1 },
  "dataset_error": null,
  "vietmap_error": null
}
```

- The first result is only known to VietMap. It wins because the whole name matches and it is near.
- The second one was found in both sources and is listed once: your row in `payload`, and the `ref_id` of VietMap.
- The third one is only in your data.

## Other ways to install

You get the same web page and API in every way.

| Way | Choose it to | You need |
| --- | --- | --- |
| [Source code](#quick-start) | Try GeoSearch or change its code | Git, Java, Node.js |
| [Download](#download) | Use it on a computer or server without building it | Nothing, Java is included |
| [Docker](#docker) | Run it in a container, for example on a Linux server | Docker |

### Download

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
.env.example                    all settings with their defaults
docs/                           the documentation as PDF
```

Now [connect VietMap](#connect-vietmap), [load the sample](#5-load-the-sample) from `import/samples` and search.

<details>
<summary>What are the other files of a release?</summary>

| File | For |
| --- | --- |
| `geosearch-<version>.jar` | Any system that has Java 21: `java -jar geosearch-<version>.jar` |
| `geosearch-server-<version>.jar` | The server without the web page, when you build your own |
| `geosearch-web-<version>.zip` | The web page alone, to put on a web server such as Nginx. It does not work without the server |
| `docker-compose.yml` | [Docker](#docker) without the source code |
| `openapi.json`, `geosearch.postman_collection.json` | The description of the API, for tools and Postman |
| `SHA256SUMS` | Checksums, to verify a download |

</details>

### Docker

**Step 1.** Install [Docker Desktop](https://docs.docker.com/get-started/get-docker/), or Docker Engine on a server, and start it.

**Step 2.** Get the code, build it and start it. Docker brings Java and Node.js itself:

```bash
git clone https://github.com/KhoaDoesTech/GeoSearch.git
cd GeoSearch
docker compose up -d --build
```

**Step 3.** Open the web page: <http://localhost:8080>. Now [connect VietMap](#connect-vietmap),
[load the sample](#5-load-the-sample) and search.

| To | Run |
| --- | --- |
| See the messages | `docker compose logs -f` |
| Stop it, and keep the data | `docker compose down` |
| Start it again | `docker compose up -d` |

On a server you do not need the source code. Put the `docker-compose.yml` of the
[latest release](https://github.com/KhoaDoesTech/GeoSearch/releases/latest) into an empty folder and run
`docker compose up -d` there. It uses the image `ghcr.io/khoadoestech/geosearch`.

## Connect VietMap

VietMap Autocomplete is the second source of the hybrid search. It needs a key of your own, and there is a
[free quota](https://maps.vietmap.vn/web#pricingSection).

1. Register at <https://maps.vietmap.vn/console-v2/register> and confirm the e-mail. The
   [instructions of VietMap](https://maps.vietmap.vn/docs/map-api/console/register-api-key/) show it in pictures.
2. A second e-mail brings two keys. Copy the one named **Services**, not **Tilemap**.
3. Write it into the file [`.env`](#settings):

   ```ini
   VIETMAP_API_KEY=your-services-key
   ```

4. Start GeoSearch again. The results of VietMap now appear in blue, between your own places in green.

To test the key, run `.\geosearch.cmd check --vietmap` on Windows or `./geosearch.sh check --vietmap` on Linux and macOS.
GeoSearch keeps the answers of VietMap for 10 minutes, so the same search again does not use up quota.

## Load your own data

**Step 1. Prepare a table** in Excel, CSV or JSON with these columns:

| Column | Required | Content | Example |
| --- | --- | --- | --- |
| `Id` | Yes | Your own code of the place, which never changes | `HM-00001` |
| `Name` | Yes | The name that users search for | `Nhà Thuốc Hoa Mai` |
| `Point` | Yes | Latitude and longitude in one cell: `lat,lng` | `10.757,106.676` |
| `Address` | Recommended | The complete address with its province | `197 Trần Phú, Phường 4, Quận 5, TP.HCM` |
| Any other | No | Kept as it is, and returned with every result | `Phone`: `028 0000 1234` |

**Tải file mẫu** on the page **Dữ liệu** gives you a small table to fill in.

**Step 2. Load it** in one of these ways:

| Way | How |
| --- | --- |
| Web page | Open **Dữ liệu** and press **Chọn file** |
| Command | Windows: `.\geosearch.cmd import places.xlsx`. Linux and macOS: `./geosearch.sh import places.xlsx`. See [Commands](#commands) |
| API | `curl -F "file=@places.xlsx" http://localhost:8080/api/v1/dataset/places` |
| Folder | Put the file into `import` (`backend/import` in the source code) and start GeoSearch again |

A place with a new `Id` is added, one with a known `Id` is replaced, and all others stay. Rows that cannot be used are
skipped and listed with the reason.

## Where your data is kept

GeoSearch always searches in memory (RAM), which makes it fast. So that a restart loses nothing, your places are also kept
in **one** place and read into memory again at the next start:

| You want | Your places are kept | What to do |
| --- | --- | --- |
| To start at once | In the file `data/places.json` (`backend/data` in the source code, a volume in Docker) | Nothing, this is the default |
| Your own database | In your PostgreSQL only. GeoSearch writes no file | [Use PostgreSQL](#use-postgresql) |
| Nothing to stay | In memory only. A restart empties it | Write `GEOSEARCH_DATA_DIR=` with nothing behind it into [`.env`](#settings). Not with Docker |

**Dữ liệu** on the web page shows which one is used, as **Nơi lưu thay đổi**.

### Use PostgreSQL

Choose this when your places are already in a database, or when several servers share them.

**Step 1. Create the table** in your database:

```sql
CREATE TABLE places (
    id      text PRIMARY KEY,
    name    text NOT NULL,
    address text,
    lat     numeric(9, 6) NOT NULL,
    lng     numeric(9, 6) NOT NULL,
    payload jsonb            -- all other columns of your files
);
```

Do you have a table already? Keep it, and give it to GeoSearch as a view with these column names:
`CREATE VIEW places AS SELECT shop_id AS id, title AS name, address, lat, lng FROM shops;`

**Step 2. Write the address into `.env`**, as [Settings](#settings) explains:

```ini
GEOSEARCH_DATABASE_URL=postgresql://user:password@localhost:5432/mydatabase
```

With Docker, a database on the same computer is `host.docker.internal` instead of `localhost`.

**Step 3. Start GeoSearch again** and open **Dữ liệu** on the web page. **Nơi lưu thay đổi** now says **Database của bạn**.

What to know:

- Loading, adding, changing and deleting on the page or through the API changes the table at once.
- After a change made directly in the database, press **Đọc lại dữ liệu** or call `POST /api/v1/dataset/sync`.
- Places from before are not moved. To take them along, load the old file `data/places.json` with **Nạp file** once.
- If the database fails, searches continue with the places in memory. Changes are refused until it is back.

No PostgreSQL yet? With Docker, `start.ps1 -Database` or `./start.sh --database` in the source code starts one with samples.

### Delete all places, or use VietMap only

GeoSearch also works without places of your own. It then searches VietMap only and needs just a
[VietMap key](#connect-vietmap).

| You want | What to do |
| --- | --- |
| Delete all your places | Open **Dữ liệu**, press **Xoá hết dữ liệu** and confirm with **Xoá hết**. As a command: `delete --all --yes` |
| Also remove the files of the folder `import` | Take them out of the folder, then press **Đọc lại dữ liệu** |
| Stop using the database, but keep its table | Remove `GEOSEARCH_DATABASE_URL` from `.env` and start GeoSearch again |
| Keep your places, but leave them out of one search | Choose **VietMap** above the results, or add `sources=vietmap` to the request |

> [!WARNING]
> Deleting all places cannot be undone. With a database, it empties your table `places`.

## Settings

Every setting is optional and is read from a file named `.env` in the main folder, the one with `geosearch.cmd`:

1. Copy the template: `Copy-Item .env.example .env` in PowerShell, `cp .env.example .env` on Linux and macOS.
2. Open `.env` in a text editor and change the values you need. The others are the defaults and can stay.
3. Start GeoSearch again. With Docker, run `docker compose up -d`.

| Setting | Use it to |
| --- | --- |
| `VIETMAP_API_KEY` | [Connect VietMap](#connect-vietmap), the second source |
| `GEOSEARCH_ADMIN_KEY` | Let only those who know the key change the data |
| `GEOSEARCH_DATABASE_URL` | Keep the places in [your PostgreSQL](#use-postgresql) |
| `GEOSEARCH_PORT` | Use another port than 8080 |
| `GEOSEARCH_ALLOWED_ORIGINS` | Let web pages on another address call the API |

[`.env.example`](.env.example) lists all settings. Chapter 5 of the
[documentation](docs/GeoSearch-Documentation.pdf) explains each one.

> [!IMPORTANT]
> Set `GEOSEARCH_ADMIN_KEY` before other devices can reach the server. Without it, everyone who can reach the server can
> change its data. See [SECURITY.md](SECURITY.md).

## Commands

GeoSearch has commands for data and checks. `geosearch` alone is not installed on your system: call the script in the main
folder, in a second terminal while the server runs.

| You use | Call |
| --- | --- |
| Windows, source code or download | `.\geosearch.cmd status` |
| Linux or macOS, source code or download | `./geosearch.sh status` |
| Docker | `docker compose exec app geosearch status` |

In the source code, start GeoSearch once before, because `start.ps1` and `start.sh` build the program.

| Command | Purpose |
| --- | --- |
| `check` | Find what is wrong with the settings, the port and the data, and how to fix it |
| `validate places.xlsx` | Show which rows of a file can be used, without loading them |
| `import places.xlsx` | Add and update places from a file. `--replace` also removes all others |
| `delete HM-00001` | Delete places by their ids. `delete --all --yes` deletes all |
| `sync` | Read the folder `import` and the database again |
| `status` | Show what the running server holds |
| `search tran phu` | Try a search |
| `help` | List all commands. `help import` explains one |

To try it with the sample in the source code: `.\geosearch.cmd import backend\import\samples\places-basic.xlsx`.

## API

| Method and path | Purpose |
| --- | --- |
| `GET /api/v1/autocomplete?text=` | Hybrid search in both sources, for applications |
| `GET /api/v1/search?text=` | The same list with scores, to tune the ranking |
| `GET /api/v1/info` | Version and setup of the server |
| `GET /api/v1/dataset` | State of your data |
| `POST /api/v1/dataset/places` | Add or update places |
| `PUT /api/v1/dataset` | Replace all places |
| `GET`, `DELETE /api/v1/dataset/places/{id}` | Read or delete one place |
| `DELETE /api/v1/dataset?confirm=true` | Delete all places |
| `POST /api/v1/dataset/sync` | Read the import folder and the database again |

- **Try it in the browser:** <http://localhost:8080/scalar>
- **OpenAPI description:** <http://localhost:8080/openapi>
- **Postman:** import the [collection](docs/GeoSearch.postman_collection.json)
- **AI coding assistant:** give it [this prompt](docs/prompts/integrate-geosearch.md)

When the server runs elsewhere, use its host and port instead of `localhost:8080`. When an admin key is set, requests that
change data need it in the header `X-API-Key`.

## Open it on a phone

`localhost` only works on the computer that runs GeoSearch. For an iPhone, an Android phone or another computer in the
same network, use the [download](#download) or [Docker](#docker) and then:

1. Set `GEOSEARCH_ADMIN_KEY` and start GeoSearch again.
2. Find the address of your computer: `ipconfig` on Windows, `hostname -I` on Linux, `ipconfig getifaddr en0` on macOS.
3. Open it on the phone with the port, for example `http://192.168.1.20:8080`. If the page does not open, the firewall of
   the computer has to accept port 8080.

## Troubleshooting

Run the command `check` first: `.\geosearch.cmd check` on Windows, `./geosearch.sh check` on Linux and macOS. It names what
is wrong and how to fix it.

| What you see | What to do |
| --- | --- |
| `Java 21 or newer is needed` or `Node.js 22.12 or newer is needed` | [Install it](#1-install-the-tools), then open a **new** terminal |
| `The term 'geosearch' is not recognized` | Call the script in the main folder: `.\geosearch.cmd` with `.\` in front, see [Commands](#commands) |
| `The server is not built yet` | Start GeoSearch once with `start.ps1` or `start.sh` |
| `No server answers at …` | The command needs a running server. Start it in another terminal |
| `places.xlsx does not exist` | The name is an example. Write the path of your own file, or try `backend\import\samples\places-basic.xlsx` |
| `Port 8080 is in use` or `Port 8080 was already in use` | Another program uses it, perhaps a second GeoSearch. Stop it, or set `GEOSEARCH_PORT=8081` in `.env` |
| `start.ps1 cannot be loaded because running scripts is disabled` | Use the complete command: `powershell -ExecutionPolicy Bypass -File start.ps1` |
| The page opens, but finds nothing | No places are loaded yet, see [Load the sample](#5-load-the-sample) |
| No results of VietMap | Check that `.env` has the **Services** key, and that you started GeoSearch again |
| Rows of your file are missing | The page lists them with the reason under **dòng bị bỏ qua** |
| Docker: `cannot connect to the Docker daemon` | Start Docker Desktop and wait until it is running |

If this does not help, open an [issue](https://github.com/KhoaDoesTech/GeoSearch/issues/new/choose).

## Documentation

Everything is in one PDF: **[GeoSearch Documentation](docs/GeoSearch-Documentation.pdf)**.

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

The [quick start](#quick-start) is also the way to change the code. A change of the web page appears in the browser at once.
After a change of the server, stop with `Ctrl+C` and start again. With Docker, `start.ps1 -Database` or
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
