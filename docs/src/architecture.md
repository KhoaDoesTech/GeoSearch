# Architecture

GeoSearch is a hybrid autocomplete: one Java process that keeps all places of a company in memory, asks VietMap at the same time and merges both into one ranked list. The server with its API is the product, the web page is a demo client.

The goals, in this order: answer while the user types, rank own places by clear rules and leave the answer of VietMap as it is, wait at most 3 seconds for VietMap and never for the database, run without any required setting, and depend on no company's names or columns.

It is written in Java 21 with Spring Boot 4. Apache Lucene 10 is used as a library, Caffeine for caches, and PostgreSQL is optional. Virtual threads keep the code simple while requests wait for VietMap.

**Two builds come from the same source code.** The page is only a set of static files that uses the public API, so it can be left out, replaced or hosted elsewhere without a change to the server.

![The two builds of a release](images/two-builds.svg)

## Components

![Packages of the server and how they use each other](images/architecture-components.svg)

Each feature is a package with the usual layers inside. `ArchitectureTest` checks the rules in every build: no cycles between features, `common` knows no feature, and services know nothing of the web.

**The command line is in the same JAR.** `check` and `validate` have to judge settings and files exactly as the server does, so they run its code. A separate program would need a copy of these rules, which would soon differ. `stop` ends the process of a server on the same machine. The other commands call the API of the running server, because only the server may change its memory and its files.

## How a search works

![The way of a search through the server](images/request-flow.svg)

- The own places are searched while VietMap is still working.
- A failure of one source never fails the request. It becomes a text in `dataset_error` or `vietmap_error`.
- The list is cut to `limit` last. Otherwise a place that was cut from the own ones could come back as VietMap's copy of it.

### Understanding the text

`TextNormalizer` treats the query and the data in the same way: no accents, lower case, split into words, and short forms written out. `Synonyms` reads those from the [file of the server](data-guide.md#short-forms-and-synonyms) with the `SolrSynonymParser` of Lucene.

<!-- cols: 30 70 -->

| Written | Compared as |
|---|---|
| `Q.5`, `q5` | `quan 5`. Both words have to stand together, so `Quán Ăn 5` does not fit |
| `TP.HCM` | `thanh pho ho chi minh` |
| `Đ. Lê Lợi`, `H. Củ Chi` | `duong le loi`, `huyen cu chi` |
| `CMT8`, `Đường 3/2` | `cach mang thang 8`, `duong 3 thang 2`. `3/2` alone can also be a house, so it is found both ways |
| `cafe`, `coffee` | `ca phe`. The place is also kept as it is written, so that `thecoffeegarden` finds The Coffee Garden |

Then `PlaceText` compares each typed word with the words of a place. The first rule that fits counts:

<!-- cols: 22 62 16 -->

| Typed | Rule | Counts as |
|---|---|---|
| `nha thuoc` | The same word | 1.0 |
| `nhathuoc` | Two to four words written together, but not digits alone | 1.0 |
| `hb 24` | Two to four words that the place writes together, as `HB24`, unless they could be one Vietnamese syllable. With typed accents only when there is a digit, as in `phở 36` for `Pho36` | 1.0 |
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

What follows a brand, or other words that many names begin with, ranks like the start of a name.

## Scoring

VietMap returns no scores, so both sources get theirs from the same formula: the average of the signals that count, by their weights.

<!-- cols: 14 11 53 22 -->

| Signal | Weight | Value from 0 to 1 | Counts |
|---|---|---|---|
| `text` | 0.4 | Share of the query that was found. Rare words weigh more: `ln(1 + (N − n + 0.5) / (n + 0.5))` for a word in `n` of `N` rows | Always |
| `phrase` | 0.3 | How well the words stand together in the typed order: 1.0 at the start of the name, 0.8 at the start of the address, 0.6 elsewhere, at most 0.6 with other words between them. When the whole name was typed and then more, as `chợ phượng hà nội` for Chợ Phượng: 1.0 when the address has the rest, otherwise the share of the name, here 0.5. Only for names of two words or more | Always |
| `distance` | 0.5 | `1 / (1 + km / 10)` | With `focus`. Half the weight when words are missing |
| `region` | 0.2 | 1 inside the wanted area | With ids of an area |
| `exact` | 0.2 | 1 when `match` is `exact` | Only when true |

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

Results of VietMap keep the order in which VietMap returned them, because VietMap knows more about its places than the few fields that it sends. Without a matching own place, the list is the answer of VietMap, line by line.

Own places are ordered by three groups: all words are in the name, all words are in the name or the address, words are missing or were corrected. Inside a group the higher score comes first. So a near place with a wrong name never beats the right one. Who types a house, as in `12 lê lợi`, looks for the address, so there the address counts like a name.

![The groups of the ranking, with results of the example](images/ranking-groups.svg)

`RankedList` puts each own place where the fewest results of VietMap disagree with its score: after most of the better ones and before most of the worse ones. A place that VietMap returned too never comes later than VietMap had it.

Equal scores are decided by the whole name, then the distance, then own places before VietMap, unless they miss words of the query. With `priority=dataset` or `priority=vietmap` this source comes first, and with `priority_mode=tie` only between equal scores. When the list is cut, each source keeps a quarter of it, rounded down, for its results with all words.

### Kinds of businesses

People type the kind of a business before its name, but many lists of shops leave it out or have another word for it. `BusinessKind` knows the kinds and their words.

<!-- cols: 28 32 40 -->

| Typed | Your place | Result |
|---|---|---|
| `nhà thuốc greenmed` | `Greenmed Lê Lợi` | Fits, but counts less than a name with the kind |
| `hiệu thuốc quận 5` | `Nhà Thuốc Hoa Mai`, Quận 5 | Fits, another word for the same kind |
| `hiệu thuốc` | Each `Nhà Thuốc` | Fits |
| `bệnh viện hoa mai` | `Khách Sạn Hoa Mai` | Another kind, so only a weak match |

In the same way, an address may leave out the word for a street: `đường lê lợi` finds `12 Lê Lợi`.

### Weak matches

An own place needs half of the query. One that misses words is only shown when no own place has them all. It is also left out when another result, of either source, has much more of the query: when its `text` signal is below 60% of the best one. The limit is low on purpose, because typing errors cost words too. The place stays when its name is half of the query or its whole address was typed. So `công viên tao đàn quận 1` does not show a hospital in Quận 1.

### Duplicates

A place that both sources have should be in the list once. VietMap sends no position and no full address, so `DuplicateMerger` compares what both tell about a place. All of it has to fit. In doubt both entries stay: a place that is shown twice is a smaller error than one that is missing.

![Three checks before a result of VietMap is joined with your place](images/duplicate-checks.svg)

These examples have the address `12 Trần Phú, Phường 4, Quận 5` in your data, which is in Phường Chợ Quán today, the ward that VietMap returns:

<!-- cols: 27 39 10 24 -->

| Your place | VietMap | Entries | Why |
|---|---|:-:|---|
| `HOA MAI (tầng 2)` | `Hoa Mai 12 Trần Phú` | 1 | Same name and house |
| `BV Hoa Mai - CS2` | `Bệnh Viện Hoa Mai Đường Trần Phú` | 1 | Short form, branch on this street |
| `Hoa Mai` | `Hoa Mai 5` | 2 | The 5 is not explained |
| `Bệnh viện Hoa Mai` | `Nhà Thuốc Bệnh Viện Hoa Mai Đường Trần Phú` | 2 | A pharmacy in the hospital |
| `Khách sạn Quận 5` | `Khách Sạn Trần Phú Đường Trần Phú` | 2 | Only the kind is the same |
| `Tạp Hóa Thủy` | `Tạp Hóa Thúy Đường Trần Phú` | 2 | Other accents. Missing ones would fit |

**Brands.** Some rules need to know what a brand is. `NamePrefixes` finds the brands in your data, and nothing is configured: they are the words with which many of your names start. Many means 5 names in a list of up to 50 places, a tenth of the list up to 200, 20 names up to 2,000, and 1% above that.

**Name.** `NameComparison` reads both names together, word by word. A word has to be in both, tell where the place is, or be a common one such as `Công ty`. Capitals, spaces and short forms make no difference. More words in only one of the names need a proof:

<!-- cols: 21 36 43 -->

| Only one name has | Example | One place when |
|---|---|---|
| A branch or a remark | `Hoa Mai - CS2`, `Hoa Mai (tầng 2)` | VietMap names your street |
| A code | `SG001 - Hoa Mai` | VietMap names your street, and `Hoa Mai` is a brand or VietMap has it in several places |
| A company or a kind | `Nhà Thuốc Abc Sao Mai` for `Nhà Thuốc Sao Mai` | `Sao Mai` is a brand, or VietMap has `Abc Sao Mai` in another ward too |

Without a proof they stay two places: `Nhà Thuốc Linh Đàm` is not `Nhà Thuốc Greenmed Linh Đàm`.

**Street.** VietMap writes it into the name: `Landmark 81 Đường Điện Biên Phủ`. It has to be the street of your address, when that has one, and a house number has to be yours.

**Location.** What has to agree depends on what is known:

<!-- cols: 18 41 41 -->

| | VietMap has the name in one place | VietMap has it in several, as a chain |
|---|---|---|
| With `focus` | The distance, up to 200 m of difference, and the ward or the street | The distance, and the ward or the house number |
| Without `focus` | The ward | The ward and the street |

The ward alone does not decide when the distance is known, because the wards along a street are often confused. More than 30 km from `focus` the ward has to agree as well. A ward agrees when it is the same before or after the merger of July 2025. An address without a ward fits by the distance. Without `focus`, or more than 30 km away, it only fits when VietMap has the name, or the name on your street, in a single ward.

**Several lines for one place.** A shop of a chain takes only the best line and those with its house number, because the others are other shops. A shop that VietMap has in one place also takes a line that writes its name in another way, such as with and without the street. A market, a hospital, a station or a school is often listed several times, so it takes every line that fits. A line with a gate or another street stays. When several of your places fit one line equally well, none gets it.

The joined entry is yours. It takes what it lacks from VietMap, and the better of the two scores, because the query can fit the words of either source. All other lines stay as VietMap returned them.

**What the data cannot tell.** VietMap returns most shops without a house number, so two shops of one chain in the same street and ward can be confused. Your [names and addresses](data-guide.md#names) decide how well duplicates are found.

## VietMap

`VietmapClient` returns results or the reason why there are none, never an exception.

| Situation | Behaviour |
|---|---|
| The same search again | From memory for 10 minutes. Equal searches at the same time share one call |
| Unreachable, HTTP 5xx or no answer within 3 seconds | This search is without VietMap |
| The same for the second time in a row, and no answer to another search in the last 3 seconds | No calls for 10 seconds, so that the user does not wait after each letter. Then one search tries it again |
| Wrong key, quota used up | The same at once |
| One letter, or no key on the server | Not called |

## Security

| Risk | Protection |
|---|---|
| Strangers change data | Everything except reading needs the admin key, which is compared in constant time |
| A foreign page uses the browser of a user | No cookies or sessions. Without a key, changes from other origins are refused |
| Guessing the key, overload | Limits for each client address. Wrong keys count too |
| Hostile files | Limits on the size, the columns, the length of a row and the unpacked size. No external references in XML |
| Injection | SQL values are parameters. Search text is never parsed as query syntax |
| Secrets in logs | Keys, passwords and search texts are not logged |

Reading is open on purpose, because most installations feed a public search field. See [how to protect data](integration-guide.md#security) that is not public.

## Data

![From a file to the search](images/data-flow.svg)

- **One change at a time.** It is written to the database or to `places.json` first. If that fails, nothing has happened.
- **A broken upload changes nothing.** The server has the whole request on its disk before the change begins. The page sends a file through a service worker, `frontend/public/upload-worker.js`, which goes on when the page is closed.
- **Searches never wait.** Each works on one immutable snapshot. A change builds a new one beside it, reuses the segments that did not change, and swaps them in one step.
- **Memory is checked before.** While a file is read, GeoSearch looks at the free memory. Then `MemoryBudget` estimates old and new places together. What does not fit into 90% of the heap is refused, and the server goes on.
- **A broken source keeps the last good data.** `sync_error` names it. At the start the server tries again after 2 seconds, then in growing steps up to 1 minute, and is not ready until then.
- **Synonyms are read once**, before the first place, because places are kept as words that are already written out.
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
- `phượng`, `phường` and `phương` are the same word for finding. Of other spellings only those in the [synonyms file](data-guide.md#short-forms-and-synonyms) are known.
- The area of a place comes from its address or ids, never from its position.
- An unknown id of an area returns the own places whose area is not known.
- Branches with the same name stay separate entries, unless they also have the same address and position. Then the list shows one of them. Rows with the same `Id` are one place with several names.

## Changing the code

The [automated tests](test-results.md#automated-tests) run in every build, with a test double of VietMap and never the real one. Try a change of the ranking with `GET /search`, which shows the signals, then write the expected order as a test. Run the [load test](test-results.md) when the search of candidates changes. Its scripts are in `load-tests/`.

<!-- cols: 40 60 -->

| To change | Look at, in `com.geosearch` |
|---|---|
| Short forms and synonyms | `backend/config/synonyms.txt`, read by `common.util.Synonyms` |
| How texts become words | `common.util.TextNormalizer`, `search.model.PlaceText`, `BusinessKind` for the kinds of businesses |
| The formula and the order | `search.model.ScoringWeights`, `Score`, `SearchQuery` |
| Which places are found | `search.engine` |
| When two entries are the same place | `search.service.DuplicateMerger`, `NameComparison` for the names, `PlaceName` for the kinds of places |
| Where own places come between those of VietMap | `search.service.RankedList` |
| A parameter or field of the search | `search.dto`, `search.service.SearchQueryFactory` |
| Names of columns | `dataset.model.PlaceColumn` |
| Another file format or storage | A `TableReader` in `common.io`, a `PlaceStore` in `dataset.repository` |
| How addresses are read | `geography.service` |
| Provinces, districts and wards after a change by law | The files of `resources/vietnam-admin`, `OTHER_NAMES` of `geography.service.AddressParser`, and `features/search/provinces.ts` of the web page |
| Access and limits | `common.security` |
| A command | `cli` |

A new setting belongs into `application.yml`, `backend/.env.example` and the chapter [Settings](configuration-reference.md).
