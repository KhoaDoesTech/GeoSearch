# Changelog

The versions follow [Semantic Versioning](https://semver.org).

## 0.4.0 - 2026-12-28

### Changed

- **Results of a search no longer have the field `payload`.** The list has what it needs to be shown, and its answers are
  smaller. Read the other columns of a place of yours with `GET /api/v1/dataset/places/{id}`. A program that reads
  `payload` of a result has to be changed. The column `payload` of your own database table stays as it is
- **A result has one id, `ref_id`.** With the `source` `dataset` it is the id in your data, with `vietmap` that of
  VietMap. A program that reads `id` of a result has to read `ref_id`. A place that both sources have is yours and has
  your id
- **The settings are where they are used, and the main folder of the source code has no `.env` any more.** Those of the
  server are in `backend/.env`, also with Docker. Those of Docker alone are in `docker/.env`: `HOST_PORT` and
  `HOST_ADDRESS`, before `GEOSEARCH_PORT` and `SERVER_ADDRESS`, and the two settings of its PostgreSQL, whose address no
  longer has to be written. **Move your `.env` into the folder `backend` before you start this version with Docker**, or
  copy its missing lines when `backend/.env` exists already. Otherwise it runs without your admin key
- **The files of Docker Compose are in the folder `docker`.** Run `docker compose` there. The data in its volumes stays.
  The download and the `docker-compose.yml` of a release work as before
- `start.ps1 -Database` and `./start.sh --database` always use the database with sample places, also when `backend/.env`
  names another one. Before, trying them could change your own database
- `start.ps1` and `start.sh` build the page too, and all of GeoSearch is on <http://localhost:8080>. Before, the page was
  on port 5173, and port 8080 could show an old one. Another port is chosen with `-BackendPort` or `--backend-port`,
  which replaces the variables `BACKEND_PORT` and `FRONTEND_PORT`. `npm run dev` in `frontend` still shows changes of the
  page at once

### Added

- **Your own short forms and synonyms.** They are in the file `config/synonyms.txt`, in the format of Apache Solr and
  Lucene, such as `nthm => nhà thuốc hoa mai`. The usual ones are already there. The setting `GEOSEARCH_SYNONYMS_FILE`
  names another file, and the command `check` finds wrong lines. With the published Docker image, take the
  `docker-compose.yml` of this release
- The short forms also count in the addresses of your places: with `hp => hải phòng`, the filters know the city of `HP`
- **No fixed limit of rows or of the size of a file any more.** Files are read row by row from the disk, and there can be
  as many places as fit into the memory. Data that does not fit is refused before anything changes. The setting
  `GEOSEARCH_MAX_UPLOAD_SIZE` no longer exists, so remove it from your `.env`. Behind a proxy, allow large requests there
- The log after a start and the command `check` say where the settings and the synonyms come from, and name an `.env`
  with another name or in another folder, such as `.env.txt`
- **The command `stop`** stops a server that has no window, such as one that was started by a double click on the JAR file.
  The log after a start names it
- **GeoSearch starts together with the computer** after a double click on `service\install.cmd` on Windows, or
  `sudo ./service/install.sh` on Linux and macOS, from any folder. `uninstall` undoes it
- **A file arrives also when something goes wrong.** After a lost connection or a restart of the server, the page sends it
  again for about 40 seconds. The page can be closed meanwhile: the browser sends the rest for up to about five minutes,
  and the page shows the result when it is opened again. Closing needs HTTPS, or a browser on the computer of the server
- Clear answers when the disk of the server is full, or when a file does not arrive completely
- The API reference has a complete answer for each search, sends its sample request to both sources, and explains how to
  read all columns of a place

## 0.3.0 - 2026-12-25

### Changed

- **Results of VietMap keep the order and the lines of VietMap**, and your places are put between them. Before, they
  were sorted again, so that a gate or a car park could come before the place itself. VietMap also gets the text as it
  was typed, with its accents
- **The settings of the source code are in `backend/.env`**, with the template `backend/.env.example`. The `.env` in the
  main folder is for Docker Compose. Without a `backend/.env`, the start scripts still read it. Started in another way,
  such as in an IDE, the server does not: move your settings to `backend/.env`
- `q5` and `phường 4` find places in that district or ward, and no longer names that have these words apart, such as
  `Quán Ăn 5`
- Rows whose name is longer than 500 characters are skipped, because such a text is in the wrong column
- A missing `id` and a wrong `delete_missing` or `confirm` have the code `INVALID_PARAMETER`, with the name in
  `parameter`. It was `INVALID_REQUEST`

### Added

- Run only the API, without the web page and Node.js: `start.ps1 -BackendOnly`, `./start.sh --backend-only`, or the
  folder `backend` on its own, which has a README now
- Short forms and other spellings: `bv`, `ks`, `kcn`, `thpt`, `ubnd` and other usual ones, `cafe` for `cà phê`, `hb 24`
  for `HB24`, `lê văn sĩ` for `Lê Văn Sỹ`, `cmt8` and `3/2` for the streets `Cách Mạng Tháng 8` and `3 Tháng 2`,
  `đ. lê lợi` for `12 Lê Lợi`, and `sài gòn` for Hồ Chí Minh City
- The kind of a business can be typed alone, before a name or before an area, also when your list has another word for
  it or none: `nhà thuốc greenmed` finds your `Greenmed Lê Lợi`, and `hiệu thuốc quận 5` each `Nhà Thuốc` there
- Typing errors that happen to be another word are corrected when no place has all the words, such as
  `tiệm bánh ánh đông` for `Tiệm Bánh Ánh Dương`. With a typing error, being near counts less
- Positions can be written in brackets, as `(10.77, 106.7)`, and with a decimal comma, as `10,77;106,7`, wherever one
  can be entered
- More forms of addresses: without commas (`197 Trần Phú P4 Q5 TPHCM`), without the province (`45 Trần Phú, Nha Trang`),
  old wards without their district, units that changed their kind, and names such as `Danang`, `HCMC` and `BR-VT`
- The documentation shows how often the right place is found, how that was measured, and which places can still be
  listed twice

### Fixed

Duplicates:

- Most places that both sources have were shown twice. VietMap writes the street and often the company into the name
  (`Nhà Thuốc Abc Sao Mai Đường Trần Phú` for `Nhà Thuốc Sao Mai`), and measures a distance in degrees, which is up to
  9% more from east to west
- Accents, short forms, codes (`SG001 - Hoa Mai`), remarks in brackets, branches (`Hoa Mai - CS2`) and another word for
  the same kind (`Hiệu thuốc`, `Nhà thuốc`) no longer make two places of one
- Two places whose names differ only in their accents, such as `Tạp Hóa Thủy` and `Tạp Hóa Thúy`, or that are on
  different streets, could become one

Search:

- Own places that match only a small part of the query were shown among good results of VietMap
- With typed accents, places with a short form such as `Cafe` or `Q.5` came after others
- `12 lê lợi` or `12/5 lê lợi` showed houses with this number in other cities before your place at that address
  nearby
- One slow or failed answer of VietMap stopped its results for all searches of the next 10 seconds. Now it takes two in
  a row, and afterwards a single search tries it again
- `dataset_error` was `null` when your places could not be loaded, as if there were none
- A filter by a ward of today also returned places of old wards that were split and have no part in it
- A place of both sources had no `ref_id`, `categories` and `entry_points` in `data_old` and `data_new`
- In `115, Nguyễn Cư Trinh, Quận 1` the street was read as the ward with the same name, and
  `61 Đinh Tiên Hoàng, Hoàn Kiếm, Hà Nội` only as Hà Nội, without its district

Your data:

- Text that an `.xlsx` file holds as the result of a formula, or that another program wrote as one, lost its leading
  zeros: the Id `007` became `7`
- The result of a `TRUE` or `FALSE` formula in Excel became `1` or `0`, and a JSON file in UTF-16 was read as a CSV file
- A place that was added with the Id of one in the import folder could not be deleted. Now the one of the file is there
  again
- `check` called saved places damaged when only the memory was too small for them, and refused the origins of apps, such
  as `capacitor://localhost`. It now also tells what the running server could not read

Page and start scripts:

- The page used filters with the text of the last search, not with what is in the search field, and lost what was typed
  into the form of a place while it was being saved
- `start.ps1` and `start.sh` opened the page before the server was ready, so that the first searches failed
- Building the server again while it was running from `start.ps1` or `start.sh` broke the running one, and `Ctrl+C` in
  Git Bash on Windows could leave it running

## 0.2.1 - 2026-12-23

- `.env.example` is a short list of the settings with their defaults. The documentation explains them, in chapter 5
- The README and the documentation start with the hybrid search: how your places and VietMap become one list

## 0.2.0 - 2026-12-23

- **Changed:** the server starts without places, also as a download and from the source code. The demo file
  `data-test-demo.xlsx` is gone: load `import/samples/places-basic.xlsx` instead, 100 places with the columns `Id`,
  `Name`, `Address` and `Point`
- Delete all places at once, to use VietMap only: **Xoá hết dữ liệu** on the page, `DELETE /api/v1/dataset?confirm=true`
  or `geosearch delete --all --yes`
- The log and `geosearch check` tell when an old `places.json` is not read any more because there is a database
- Commands work from the source code too: `.\geosearch.cmd` on Windows, `./geosearch.sh` on Linux and macOS
- `GET /api/v1/dataset/places?id=` finds places whose id has `/`, `\`, `;` or `%`. `storage` of the state can be `memory`
- Downloads for macOS (Apple silicon and Intel) and for Linux on ARM
- The start page shows how to set up both sources: load a file, and register for a VietMap key
- Web page for phones: filters behind one button, and an icon for the home screen of iOS and Android
- The details of a place list only the columns that are not shown above already
- Examples in Swift and Kotlin, on the page and in the documentation
- The log names the addresses of the page, the API and the API reference after the start
- One PDF with ten chapters instead of nine documents, with complete addresses, the way to a VietMap key and the use on
  phones
- Removed the sample `places-200.json`
- **Fixed:** a file with very many columns or rows could use up the memory and stop the server from answering. It is now
  refused with `DATA_TOO_LARGE`
- **Fixed:** buttons and panels of the web page moved when a filter, a question or a message appeared
- **Fixed:** an edit without a name or with wrong coordinates could delete one name of a place
- **Fixed:** a file that cannot be read in the import folder kept the places of a database from being loaded
- **Fixed:** a place whose id the database writes in another way, such as a UUID in capitals, was deleted but still found
- **Fixed:** searches became slower with every update of a large data set
- Positions with the longitude first, such as `106.7,10.77`, are recognised and corrected in every file, in the API and
  on the page. Before, these rows were skipped
- **Fixed:** a CSV file with text after a closing quote lost the rows below without a word. It is now refused, with the
  number of the row
- **Fixed:** the best result could be one with other accents than typed, and names with an apostrophe were not found
- **Fixed:** the result list jumped while VietMap was slow, and panels closed or lost the keyboard focus
- **Fixed:** a place that was deleted in the database directly could not be removed from the search
- **Fixed:** a sheet that is hidden in Excel was read, and `#N/A` became a value
- **Fixed:** a wrong setting stopped the server with a long technical error. It now names the setting. An upload limit
  without its unit, such as `100`, is refused
- **Fixed:** damaged saved places were only mentioned in the log. The page says so now
- **Fixed:** `.env` saved by Windows as UTF-16 was ignored
- **Fixed:** invisible spaces in `Id`, `Point` and column names, and empty rows, caused errors

## 0.1.0 - 2026-12-22

First version.

- One ranked list from your own places and VietMap Autocomplete v4
- Vietnamese search: without accents, partly typed, joined words, small typing errors, old and new administrative units
- Data from Excel, CSV, JSON, PostgreSQL, the web page and the API
- Command line tool `geosearch` to check settings, validate and import files, and see the state of a server
- Web page to search, manage the data and try the API
- Server alone, page and server together, or the page on another address, each with its own download
- `GET /api/v1/info` says what a server is set up for
- Docker image, and downloads for Windows and Linux that need no Java
- Documents as PDF, and a prompt for AI assistants that integrate GeoSearch
