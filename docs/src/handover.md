# Delivery and acceptance

## What is delivered

<!-- cols: 26 74 -->

| | |
|---|---|
| Product | GeoSearch, version {{version}}: hybrid autocomplete over your own places and VietMap |
| Delivered by | VIETMAP Application Joint Stock Company |

| Item | Content |
|---|---|
| **Server** | **Main delivery.** The API and the commands, as a JAR file for Java 21 and as a Docker image |
| Server with demo page | The same with a web page to search and to maintain places, also as a download with Java for Windows, Linux and macOS |
| Phones | The web page in Safari on iOS and in Chrome on Android. Sample code in Swift and Kotlin for your own app |
| For developers | `openapi.json`, a Postman collection and a prompt for AI assistants |
| Sample data | 100 and 10,000 made-up places. The server itself starts without places |
| Source code | Server, demo page, tests and documents, under the Apache License 2.0 |

## Test results

All {{tests}} automated tests of the server passed. They cover {{coverage}} of its code.

The load tests were run with k6 on an Intel Core i5-12400 (6 cores) with 16 GB of memory, Windows 11 and Java 21. k6 ran on the same computer, and VietMap was not called.

<!-- cols: 11 32 15 11 11 11 9 -->

| Places | Test | Searches per second | Median | 95% under | 99% under | Failed |
|--:|---|--:|--:|--:|--:|--:|
| 10,000 | 300 searches per second | 300 | 1.6 ms | 5.0 ms | 6.8 ms | 0% |
| 10,000 | 32 users without pauses | 3,868 | 7.7 ms | 16.4 ms | 22.1 ms | 0% |
| 10,000 | Searches while places change | 101 | 2.6 ms | 4.9 ms | 7.2 ms | 0% |
| 100,000 | 300 searches per second | 300 | 4.1 ms | 12.4 ms | 16.7 ms | 0% |
| 100,000 | 32 users without pauses | 826 | 34.7 ms | 68.4 ms | 106.2 ms | 0% |
| 100,000 | Searches while places change | 101 | 4.8 ms | 14.2 ms | 36.1 ms | 0% |

For comparison, 50 people who type at the same moment, with 5 searches per second each, make 250 searches per second. A CSV file with 10,000 places is ready to search after 3 s, one with 100,000 places after 12 s.

## Responsibilities

| Customer | VIETMAP |
|---|---|
| Server, network, HTTPS, monitoring and backup | New versions of the program and of the administrative units |
| Content of the places and their updates | Issuing the VietMap key after your [registration](deployment-guide.md#vietmap-key) |
| Quota of the VietMap key, installing new versions | Answers to questions at {{support}} |

## Acceptance checklist

Do these checks on the server that will be used. Afterwards both sides sign the page **Document approval** at the start of this document.

<!-- cols: 7 45 38 10 -->

| No. | Check | Expected result | Passed |
|---|---|---|---|
| 1 | [Install](deployment-guide.md#install) and start the server | The readiness check answers `UP` | ☐ |
| 2 | Load your own data | It shows loaded and skipped rows | ☐ |
| 3 | Search for one of them without accents | The place is in the list | ☐ |
| 4 | Add, change and delete one place | The next search shows each change | ☐ |
| 5 | Restart the server | All places are still there | ☐ |
| 6 | Set the admin key, change data without it | Refused with status 401 | ☐ |
| 7 | Set the VietMap key, search for an address | Results of both sources in one list | ☐ |
| 8 | Call the API from your own application | The application shows the results | ☐ |
| 9 | Make a [backup and restore](deployment-guide.md#backup-and-restore) it | All places are there again | ☐ |

Open points and agreements that belong to this acceptance:

<div class="notes"></div>
