# Changelog

The versions follow [Semantic Versioning](https://semver.org).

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
