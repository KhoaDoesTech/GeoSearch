# Architecture

GeoSearch is a hybrid autocomplete: one Java process that keeps all places of a company in memory, asks VietMap at the same time and merges both into one ranked list. The server with its API is the product, the web page is a demo client.

The goals, in this order: answer while the user types, rank both sources by the same rules, never wait for a slow VietMap or database, run without any required setting, and depend on no company's names or columns.

It is written in Java 21 with Spring Boot 4. Apache Lucene 10 is used as a library, Caffeine for caches, and PostgreSQL is optional. Virtual threads keep the code simple while requests wait for VietMap.

**Two builds come from the same source code.** The page is only a set of static files that uses the public API, so it can be left out, replaced or hosted elsewhere without a change to the server.

![The two builds of a release](images/two-builds.svg)

## Components

![Packages of the server and how they use each other](images/architecture-components.svg)

Each feature is a package with the usual layers inside. `ArchitectureTest` checks the rules in every build: no cycles between features, `common` knows no feature, and services know nothing of the web.

**The command line is in the same JAR.** `check` and `validate` have to judge settings and files exactly as the server does, so they run its code. A separate program would need a copy of these rules, which would soon differ. The other commands call the API of the running server, because only the server may change its memory and its files.

## How a search works

![The way of a search through the server](images/request-flow.svg)

- The own places are searched while VietMap is still working.
- A failure of one source never fails the request. It becomes a text in `dataset_error` or `vietmap_error`.
- The list is cut to `limit` last. Otherwise a place that was cut from the own ones could come back as VietMap's copy of it.

### Understanding the text

`TextNormalizer` treats the query and the data in the same way: no accents, lower case, split into words, short forms written out. `Q.5` and `q5` become `quan 5`, `TP.HCM` becomes `thanh pho ho chi minh`. Then `PlaceText` takes the first way in which a word fits:

<!-- cols: 22 62 16 -->

| Typed | Rule | Counts as |
|---|---|---|
| `nha thuoc` | The same word | 1.0 |
| `nhathuoc` | Two to four words written together, but not digits alone | 1.0 |
| `nha th` | The last word is not finished | 0.7 |
| `phuogn` | One typing error, from 4 letters on, without digits, first letter right | 0.6 |

Typed accents do not decide what is found, only the order: places written with other accents move back. A missing tone counts as not typed yet.

`AddressParser` reads the province, district and ward of each address once, when it is loaded, and `AdminDirectory` adds the units on the other side of the merger of July 2025. So both forms find the place. What is not certain stays empty and is never guessed.

### Finding candidates

The places are divided into segments, which are built in parallel. Each has two structures in memory:

<!-- cols: 24 38 38 -->

| Structure | Finds | How |
|---|---|---|
| `PrefixSuggester` | The start of a name, of a word in the name, and of an address | `AnalyzingSuggester` of Lucene, an automaton whose time depends on the text and hardly on the number of places |
| `KeywordIndex` | Words in any order, units, joined words, typing errors | Inverted index of Lucene: the 200 best places, and with a position also the 200 nearest |

Words that many names begin with, such as a brand, are found in the data by `NamePrefixes`. What follows them ranks like the start of a name, so nothing has to be configured.

## Scoring

VietMap returns no scores, so both sources get theirs from the same formula: the average of the signals that count, by their weights.

<!-- cols: 14 11 53 22 -->

| Signal | Weight | Value from 0 to 1 | Counts |
|---|---|---|---|
| `text` | 0.4 | Share of the query that was found. Rare words weigh more: `ln(1 + (N − n + 0.5) / (n + 0.5))` for a word in `n` of `N` rows | Always |
| `phrase` | 0.3 | 1.0 at the start of the name, 0.8 at the start of the address, 0.6 elsewhere, up to 0.6 in parts | Always |
| `distance` | 0.5 | `1 / (1 + km / 10)` | With `focus` |
| `region` | 0.2 | 1 inside the wanted area | With ids of an area |
| `exact` | 0.2 | 1 when the query is the whole name | Only when true |

Example: `text=tran phu` with `focus=10.7769,106.7009` on the sample `places-basic.xlsx` and a test double of VietMap.

<!-- cols: 20 40 40 -->

| | Trần Phú (VietMap) | Siêu Thị Mini Mỹ Hạnh Trần Phú |
|---|---|---|
| `text` | 0.4 × 1 | 0.4 × 1 |
| `phrase` | 0.3 × 1 | 0.3 × 0.6 |
| `distance` | 0.8 km: 0.5 × 0.9259 | 7.946 km: 0.5 × 0.5572 |
| `exact` | 0.2 × 1 | Does not count |
| Sum / weights | 1.3630 / 1.4 | 0.8586 / 1.2 |
| **`score`** | **0.9735** | **0.7155** |

### Order

The match group comes before the score. So a near place with a wrong name never beats the right one:

![The groups of the ranking, with results of the example](images/ranking-groups.svg)

Equal scores are decided by the whole name, then the distance, then own places before VietMap. With `priority` the favoured source comes first, or only between equal scores. When the list is cut, each source keeps a quarter of it for its results with all words.

### Duplicates

`DuplicateMerger` joins an own place and a VietMap result only when it can be sure, because a wrong merge loses a place and a missed one only shows a line twice. VietMap gives no position, so the names have to be the same and, with `focus`, the distances may differ by at most 100 m, while house numbers and districts must not contradict each other. Without `focus` the addresses have to agree. The own entry stays and takes what it lacks from VietMap.

## VietMap

`VietmapClient` returns results or the reason why there are none, never an exception.

| Situation | Behaviour |
|---|---|
| The same search again | From memory for 10 minutes. Equal searches at the same time share one call |
| No answer within 3 seconds | Given up |
| Unreachable, wrong key, quota used up | No calls for 10 seconds, so that not every key waits |
| One letter, or no key on the server | Not called |

## Security

| Risk | Protection |
|---|---|
| Strangers change data | Everything except reading needs the admin key, which is compared in constant time |
| A foreign page uses the browser of a user | No cookies or sessions. Without a key, changes from other origins are refused |
| Guessing the key, overload | Limits for each client address. Wrong keys count too |
| Hostile files | Limits on size, rows, columns and unpacked size. No external references in XML |
| Injection | SQL values are parameters. Search text is never parsed as query syntax |
| Secrets in logs | Keys, passwords and search texts are not logged |

Reading is open on purpose, because most installations feed a public search field. See [how to protect data](integration-guide.md#security) that is not public.

## Data

![From a file to the search](images/data-flow.svg)

- **One change at a time.** It is written to the database or to `places.json` first. If that fails, nothing has happened.
- **Searches never wait.** Each works on one immutable snapshot. A change builds a new one beside it, reuses the segments that did not change, and swaps them in one step.
- **Memory is checked before.** While a file is read, GeoSearch looks at the free memory. Then `MemoryBudget` estimates old and new places together, with 2,300 bytes for each place, 50 for each filled column and 2 for each letter. What does not fit into 90% of the heap is refused, and the server goes on.
- **A broken source keeps the last good data.** `sync_error` names it. At the start the server tries again after 2 seconds, then in growing steps up to 1 minute, and is not ready until then.
- **Nothing is polled.** `sync` says when files or rows are complete.

For the same `Id`, the database or `places.json` wins over the import folder.

## Decisions and limits

<!-- cols: 25 37 38 -->

| Decision | Reason | Rejected |
|---|---|---|
| Lucene inside the process, all places in memory | One program, milliseconds, full control of the ranking | Elasticsearch: a second system for data that fits into memory. PostgreSQL: weak with typing errors and joined words |
| The server calls VietMap | The key stays secret, one order for both sources | Joining two lists in the browser |
| `sync` instead of watching files | Works on every file system and gives an answer | Watching: half-copied files |
| One key instead of users | Changes come from a few programs | Accounts in GeoSearch |

What follows from this:

- Each server holds all places. Its memory sets the limit, and each one has to be told about changes.
- `phượng`, `phường` and `phương` are the same word for finding. There are no synonyms, such as `TDP` for `tổ dân phố`.
- The area of a place comes from its address or ids, never from its position.
- An unknown id of an area returns the own places whose area is not known.
- Branches with the same name stay separate entries, unless they also have the same address and position. Then the list shows one of them. Rows with the same `Id` are one place with several names.

## Changing the code

{{tests}} tests run in every build and cover {{coverage}}. They use a test double of VietMap, never the real one. Try a change of the ranking with `GET /search`, which shows the signals, then write the expected order as a test. Run the [load test](handover.md#test-results) when the search of candidates changes. Its scripts are in `load-tests/`.

<!-- cols: 40 60 -->

| To change | Look at, in `com.geosearch` |
|---|---|
| Short forms and words | `common.util.TextNormalizer`, `search.model.PlaceText` |
| The formula and the order | `search.model.Score`, `search.model.SearchQuery` |
| Which places are found | `search.engine` |
| When two entries are the same place | `search.service.DuplicateMerger` |
| A parameter or field of the search | `search.dto`, `search.service.SearchQueryFactory` |
| Names of columns | `dataset.model.PlaceColumn` |
| Another file format or storage | A `TableReader` in `common.io`, a `PlaceStore` in `dataset.repository` |
| Units and addresses | `geography.service` |
| Access and limits | `common.security` |
| A command | `cli` |

A new setting belongs into `application.yml`, `.env.example` and the chapter [Settings](configuration-reference.md).
