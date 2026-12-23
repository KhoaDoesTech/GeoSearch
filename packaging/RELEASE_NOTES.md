Hybrid autocomplete for Vietnam: GeoSearch searches your own places and VietMap at the same time and merges both into one
ranked list. Choose one file, all others are optional:

| Your system | Download | Start |
| --- | --- | --- |
| Windows | `geosearch-…-windows-x64.zip` | `geosearch.cmd` |
| Linux, x86 or ARM | `geosearch-…-linux-x64.tar.gz` or `…-linux-arm64.tar.gz` | `./geosearch.sh` |
| macOS, Apple silicon or Intel | `geosearch-…-macos-arm64.tar.gz` or `…-macos-x64.tar.gz` | `./geosearch.sh` |
| Docker | `docker-compose.yml` | `docker compose up -d` |
| Any system with Java 21 | `geosearch-….jar` | `java -jar geosearch-….jar` |

Then open <http://localhost:8080>. The server starts without places. The downloads for Windows, Linux and macOS include
Java, the documentation as PDF and samples in `import/samples`. On Windows, unpack into a path with English letters only. macOS can
block the first start, because Apple has not checked this program:
[allow it in the settings](https://support.apple.com/en-us/102445).

What is new: [CHANGELOG.md](https://github.com/KhoaDoesTech/GeoSearch/blob/main/CHANGELOG.md)

<details>
<summary>For developers and administrators</summary>

| File | Content |
| --- | --- |
| `geosearch-server-….jar` | The server without the web page, for your own interface |
| `geosearch-web-….zip` | The web page alone, for a web server in front of the API |
| `openapi.json`, `geosearch.postman_collection.json` | The API, to generate a client and to try requests |
| `SHA256SUMS` | Checksums of all files |

Docker images: `ghcr.io/khoadoestech/geosearch`, tag `…` with the web page, tag `…-server` without it.

</details>
