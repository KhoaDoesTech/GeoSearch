<div align="center">

# GeoSearch

**Hybrid autocomplete for places and addresses in Vietnam:<br>your own places and VietMap, in one ranked list.**

[![CI](https://github.com/KhoaDoesTech/GeoSearch/actions/workflows/ci.yml/badge.svg)](https://github.com/KhoaDoesTech/GeoSearch/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/KhoaDoesTech/GeoSearch)](https://github.com/KhoaDoesTech/GeoSearch/releases/latest)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

[Documentation](docs/GeoSearch-Documentation.pdf) ·
[Download](https://github.com/KhoaDoesTech/GeoSearch/releases/latest) ·
[Quick start](#quick-start) ·
[Your data](#your-data) ·
[Synonyms](#short-forms-and-synonyms) ·
[Settings](#settings) ·
[API](#api) ·
[Changelog](CHANGELOG.md)

<img src="docs/src/images/page-results.png" width="820"
     alt="Search results: your own places in green and places of VietMap in blue, in one ranked list">

</div>

## Why GeoSearch

VietMap knows the streets, addresses and public places of the whole country, but not your shops, customers or warehouses.
Your own data knows those, but not the addresses around them. With GeoSearch, your application asks one API and gets both.

![A search goes to your places and to VietMap at the same time, and comes back as one list](docs/src/images/hybrid.svg)

- **One ranked list.** Both sources are searched at the same time and rated by the same rules. A place that both have
  appears once, as yours.
- **Each source also works alone.** Without places of your own, the list is exactly the answer of VietMap. Without a
  VietMap key, or when VietMap fails, it has your places.
- **Made for Vietnamese.** Finds text without accents, unfinished and joined words (`nhathuoc`), small typing errors, and
  addresses from before and after the merger of July 2025.
- **Your own short forms and synonyms.** Usual ones such as `q5`, `tphcm` and `bv` are built in. Add those of your brand
  with one line in a text file, such as `nthm => nhà thuốc hoa mai`. [See how](#short-forms-and-synonyms).
- **Your data as it is.** Reads Excel, CSV, JSON and PostgreSQL, and keeps all your columns. A database is optional.
- **Runs on your side.** One server with a REST API, a web page and commands, on Windows, Linux, macOS or Docker.

## Quick start

### 1. Start the server

Take the file for your system from the [latest release](https://github.com/KhoaDoesTech/GeoSearch/releases/latest). The
downloads for Windows, Linux and macOS include Java, so nothing else has to be installed.

| Your system | File | Start | Stop |
| --- | --- | --- | --- |
| **Windows** | `geosearch-…-windows-x64.zip` | Unpack it, double-click `geosearch.cmd` | Close its window, or press `Ctrl+C` |
| **Linux** | `geosearch-…-linux-x64.tar.gz`, or `linux-arm64` | Unpack it, run `./geosearch.sh` | `Ctrl+C` |
| **macOS** | `geosearch-…-macos-arm64.tar.gz`, or `macos-x64` for Intel | Unpack it, run `./geosearch.sh` | `Ctrl+C` |
| **Docker** | [`docker-compose.yml`](https://github.com/KhoaDoesTech/GeoSearch/releases/latest/download/docker-compose.yml) in an empty folder | `docker compose up -d` | `docker compose stop` |
| **Java 21** | `geosearch-….jar` in an empty folder | `java -jar geosearch-….jar` | `Ctrl+C` |

Then open <http://localhost:8080>.

- **No window to close?** Run the command `stop` in the folder of GeoSearch: `.\geosearch.cmd stop`, `./geosearch.sh stop`
  or `java -jar geosearch-….jar stop`.
- **Windows** needs a path with English letters only, on any drive, such as `D:\GeoSearch`. If it warns about an unknown
  program, choose **More info**, then **Run anyway**.
- **macOS** blocks the first start. [Allow it once](https://support.apple.com/en-us/102445).
- **To start it together with the computer**, which is optional, use the folder `service` in the download: double-click
  `service\install.cmd` on Windows, or run `sudo ./service/install.sh` on Linux and macOS. `uninstall` beside it stops the
  server and undoes this. Docker does it by itself.
- **To update or remove it**, see your system in the chapter Installation of the
  [documentation](docs/GeoSearch-Documentation.pdf).

To run it from its code, see [Source code](#source-code).

### 2. Load places

A new server has none. Press **Nạp file** on the page and choose
[`places-basic.xlsx`](https://github.com/KhoaDoesTech/GeoSearch/raw/main/backend/import/samples/places-basic.xlsx), a sample
with 100 made-up places. A download also has it in `import/samples`.

### 3. Connect VietMap

This is optional and needs a key of your own. There is a [free quota](https://maps.vietmap.vn/web#pricingSection).

1. [Register at VietMap](https://maps.vietmap.vn/console-v2/register). You get two keys by e-mail. Take the one named
   **Services**, not **Tilemap**.
2. Write it into a file named `.env`, in [the place for your system](#settings), and start GeoSearch again.
   In Notepad, save it with the type **All files**, otherwise it becomes `.env.txt`:

   ```ini
   VIETMAP_API_KEY=your-services-key
   ```

### 4. Search

Type `tran phu` on the page, or call the API. In PowerShell, write `curl.exe` instead of `curl`:

```bash
curl "http://localhost:8080/api/v1/autocomplete?text=tran+phu&focus=10.7769,106.7009&limit=3"
```

The answer, shortened to its main fields and with a made-up result of VietMap:

```json
{
  "query": "tran phu",
  "results": [
    {
      "source": "vietmap",
      "ref_id": "vm:STREET:1A2B",
      "display": "Trần Phú, Phường Chợ Quán, Thành phố Hồ Chí Minh",
      "distance": 0.8,
      "point": null
    },
    {
      "source": "dataset",
      "ref_id": "HM-00074",
      "display": "Siêu Thị Mini Mỹ Hạnh Trần Phú, 319 Điện Biên Phủ, Xã Minh Thạnh, Thành phố Hồ Chí Minh",
      "distance": 7.946,
      "point": "10.718067,106.742185"
    },
    {
      "source": "dataset",
      "ref_id": "HM-00066",
      "display": "Nhà Thuốc Tân Tiến Trần Phú, 368 Phan Đình Phùng, Xã An Phước, Tỉnh Đồng Nai",
      "distance": 24.2375,
      "point": "10.931716,106.857136"
    }
  ],
  "total": { "dataset": 8, "vietmap": 1 },
  "dataset_error": null,
  "vietmap_error": null
}
```

| Field | Meaning |
| --- | --- |
| `source` | Where the place comes from: `dataset` is your data, `vietmap` is VietMap |
| `ref_id` | Its id there: your own, or the one for the Place API of VietMap |
| `distance` | Kilometres to `focus`, the position of the user. Nearer places come first |

## Your data

Prepare a table in Excel, CSV or JSON with these columns. All others are kept as they are:

| Column | Required | Content | Example |
| --- | --- | --- | --- |
| `Id` | Yes | Your own code of the place, which never changes | `HM-00001` |
| `Name` | Yes | The name that users search for, with the brand | `Nhà Thuốc Hoa Mai` |
| `Point` | Yes | Latitude and longitude. In Vietnam, both `lat,lng` and `lng,lat` are understood | `10.757,106.676` |
| `Address` | Recommended | The complete address with its province | `197 Trần Phú, Phường 4, Quận 5, TP.HCM` |

Load it in one of these ways. A place with a new `Id` is added, one with a known `Id` is replaced, and all others stay:

| Way | How |
| --- | --- |
| Web page | **Dữ liệu**, then **Chọn file** |
| Command | `import places.xlsx`, called as in [Commands](#commands) |
| API | `curl -F "file=@places.xlsx" http://localhost:8080/api/v1/dataset/places` |
| Folder | Put the file into the folder `import` and start GeoSearch again |
| PostgreSQL | Set `GEOSEARCH_DATABASE_URL`. GeoSearch reads the table `places` and writes changes to it |

GeoSearch searches in memory, so there can be as many places as fit into it. Places that you add on the page or through the
API are also saved, in your PostgreSQL or without one in `data/places.json`, so a restart loses nothing.

## Short forms and synonyms

People rarely type the name that is in your data. The file `config/synonyms.txt` tells GeoSearch which words mean the same.
It comes with about 50 usual short forms, and is yours to change. There are four kinds of lines:

| Use it for | Line | Effect |
| --- | --- | --- |
| A short form | `nthm => nhà thuốc hoa mai` | `nthm` finds `Nhà Thuốc Hoa Mai Trần Phú` |
| Several spellings of one word | `cafe, coffee, coffe => cà phê` | Each of them finds `Cà Phê Mai Anh`, and `cà phê` finds `The Coffee Garden` |
| Several names for the same thing | `hmp, hoa mai pharma, dược hoa mai` | Each of them finds the places of all |
| A word with several meanings | `sài gòn => sài gòn, thành phố hồ chí minh` | `sài gòn` finds `Khách Sạn Sài Gòn`, and the places in that city |

Save the file as UTF-8, run the command [`check`](#commands), which finds wrong lines, and start GeoSearch again. The Docker
image and the JAR file have the usual ones built in. To change them, put the
[`synonyms.txt`](https://github.com/KhoaDoesTech/GeoSearch/releases/latest) of the release into a folder `config` at
[the place for your system](#settings). The format is that of
[Apache Solr](https://solr.apache.org/guide/solr/latest/indexing-guide/filters.html#synonym-graph-filter). The
[documentation](docs/GeoSearch-Documentation.pdf) has all rules, in the chapter Your data.

## Settings

Every setting is optional. Write those you need into a file named `.env`, and start GeoSearch again. The template
[`.env.example`](backend/.env.example) has all of them.

| You use | `.env`, `import`, `config` and `data` belong |
| --- | --- |
| Windows, Linux, macOS | Beside `geosearch.cmd` or `geosearch.sh` |
| Docker | Beside `docker-compose.yml`. The data is in a volume. After a change, run `docker compose up -d` |
| JAR file | Into the folder in which you start it |
| Source code | Into the folder `backend`. What only Docker needs is in [`docker/.env`](docker/.env.example) |

| Setting | Use it to |
| --- | --- |
| `VIETMAP_API_KEY` | Get results of VietMap |
| `GEOSEARCH_ADMIN_KEY` | Let only those who know the key change the data |
| `GEOSEARCH_DATABASE_URL` | Keep the places in your PostgreSQL: `postgresql://user:password@host:5432/database` |
| `GEOSEARCH_PORT` | Use another port than 8080. In the source code with Docker, `HOST_PORT` |
| `GEOSEARCH_ALLOWED_ORIGINS` | Let web pages on another address call the API |

> [!IMPORTANT]
> Set `GEOSEARCH_ADMIN_KEY` before other devices can reach the server. Without it, everyone who can reach the server can
> change its data. See [SECURITY.md](SECURITY.md).

## API

| Method and path | Purpose |
| --- | --- |
| `GET /api/v1/autocomplete` | Hybrid search, for applications |
| `GET /api/v1/search` | The same list with scores, to tune the ranking |
| `POST /api/v1/dataset/places`, `PUT /api/v1/dataset` | Add and update places, or replace all of them |
| `GET`, `DELETE /api/v1/dataset/places/{id}` | Read all columns of a place, or delete it |

Your server has the reference with every parameter, to try in the browser: <http://localhost:8080/scalar>. For tools there
are <http://localhost:8080/openapi> and a [Postman collection](docs/GeoSearch.postman_collection.json). An AI coding
assistant can build GeoSearch into your application with [this prompt](frontend/src/features/integrate/prompt.md).

## Commands

| You use | Call, for example `check` |
| --- | --- |
| Windows, also the source code | `.\geosearch.cmd check` |
| Linux, macOS, also the source code | `./geosearch.sh check` |
| Docker, in the folder of `docker-compose.yml` | `docker compose exec app geosearch check` |
| JAR file | `java -jar geosearch-….jar check` |

`check` finds what is wrong with the settings and the data, `status` shows what the server holds, `import`, `delete` and
`sync` change the data, `search` tries a search, and `stop` stops the server. `help` lists them all.

## Source code

```bash
git clone https://github.com/KhoaDoesTech/GeoSearch.git
cd GeoSearch
```

| Way | You need | Start | Stop |
| --- | --- | --- | --- |
| Docker | Docker | `cd docker`, then `docker compose up -d --build` | `docker compose stop` |
| Windows | [JDK 21](https://adoptium.net/temurin/releases/?version=21), [Node.js 22.12](https://nodejs.org/en/download) | `powershell -ExecutionPolicy Bypass -File start.ps1` | `Ctrl+C` |
| Linux, macOS | The same | `./start.sh` | `Ctrl+C` |

Then open <http://localhost:8080>. To run only one part, read its README: the [server alone](backend/README.md) needs a JDK
21, the [web page alone](frontend/README.md) needs Node.js and a running server.

| Folder | Content |
| --- | --- |
| [`backend/`](backend) | Server: Java 21, Spring Boot 4, Lucene 10. Works on its own |
| [`frontend/`](frontend) | Web page: React, TypeScript, Vite. Works with any running server |
| [`docker/`](docker) | Docker Compose and the PostgreSQL for it |
| [`docs/`](docs/README.md) | Sources of the documentation |
| [`load-tests/`](load-tests/README.md) | Load tests with k6 |
| [`packaging/`](packaging) | What a release has: downloads, services, Nginx |

## Troubleshooting

Run the command [`check`](#commands) first. It names what is wrong and how to repair it.

| What you see | What to do |
| --- | --- |
| `VietMap is not configured on the server.` | Write the key into the `.env` for [your system](#settings) and start GeoSearch again |
| No results of VietMap, although there is a key | Run `check --vietmap`. Only the key named **Services** works |
| `Port 8080 was already in use` | Another GeoSearch may still run: use the command `stop`, or `docker compose stop`. Or choose another [port](#settings) |
| A setting has no effect | The log after the start says where the settings come from. Look for a wrong [place](#settings), or a name such as `.env.txt` |
| A phone cannot open the page | Use the address of the computer instead of `localhost`, and allow the port in its firewall |

The [documentation](docs/GeoSearch-Documentation.pdf) has more, in the chapters Installation and Operation. If it does not
help, open an [issue](https://github.com/KhoaDoesTech/GeoSearch/issues/new/choose). Report security problems privately, as
[SECURITY.md](SECURITY.md) says.

## Contributing

Bug reports, ideas and pull requests are welcome. [CONTRIBUTING.md](CONTRIBUTING.md) explains the setup, the tests and the
branches.

## License

[Apache License 2.0](LICENSE). [NOTICE](NOTICE) names the data and trademarks of others. The search of VietMap follows the
terms of VietMap.

The administrative units come from
[vietmap-company/vietnam_administrative_address](https://github.com/vietmap-company/vietnam_administrative_address). When
you provide a service to third parties, credit them: "Administrative data provided by VietMap".
