# Changelog

The versions follow [Semantic Versioning](https://semver.org).

## 0.2.0 - 2026-12-23

- **Changed:** the server starts without places, also as a download and from the source code. The demo file
  `data-test-demo.xlsx` is gone: load `import/samples/places-basic.xlsx` instead, 100 places with the columns `Id`,
  `Name`, `Address` and `Point`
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
- **Fixed:** searches became slower with every update of a large data set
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
