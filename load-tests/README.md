# Load tests

[k6](https://k6.io) scripts that measure the search under load and show that changing data does not slow it down.
Install k6 with `winget install k6`, `brew install k6` or from
[its releases](https://grafana.com/docs/k6/latest/set-up/install-k6/). They only search your own places, so VietMap is
never called.

## Run

Use a test server, not production. Turn the request limits off, because all requests come from one address. In the folder
of the project:

```bash
docker build -t geosearch .
docker run -d --name geosearch-test -p 18080:8080 \
  -e GEOSEARCH_API_REQUESTS_PER_MINUTE=0 -e GEOSEARCH_API_CHANGES_PER_MINUTE=0 \
  -v "$PWD/backend/import/samples/places-10000.csv:/app/import/places.csv:ro" geosearch
```

```bash
k6 run -e BASE_URL=http://localhost:18080 -e PROFILE=load load-tests/search.js
k6 run -e BASE_URL=http://localhost:18080 -e ALLOW_WRITES=true load-tests/update.js
```

| `search.js` with | What it does                                                            | Passes when                                         |
| ---------------- | ----------------------------------------------------------------------- | --------------------------------------------------- |
| `PROFILE=smoke`  | 2 users for 15 s: does it work (default)                                | 95% under 100 ms, 99% under 250 ms, no failed request |
| `PROFILE=load`   | `RATE` searches per second for 1 min, 300 by default                    | The same                                            |
| `PROFILE=stress` | 100 to 3,000 searches per second in 2 min, to find the limit            | No failed request                                   |
| `PROFILE=max`    | `VUS` users without pauses for 30 s, 32 by default                      | No failed request                                   |

`update.js` sends 100 searches per second while it adds and deletes 10 places again and again. It passes when 95% of the
searches take less than 150 ms and 95% of the changes less than 3 s.

Each search is made from the names and addresses of a places file: beginnings of names, whole names, names without accents,
with a typing error or with the province, and streets. Half of the partial ones have a position. Every run sends the same
ones. The answers are checked too: status, content, and that a whole name finds its place first. Set `-e DATA=<file.csv>`
when the server has other places than `places-10000.csv`, and `-e ADMIN_KEY=<key>` when `update.js` needs one.

## Results

Measured on 2026-12-22 on an Intel Core i5-12400 (6 cores) with 16 GB of memory, Windows 11 and Java 21. k6 ran on the
same computer and used part of it, so a separate server reaches more. "Before" is the version before the optimization of
December 2026, measured the same way.

| Places | Test | Version | Searches per second | Median | 95% under | 99% under | Failed |
| ------ | ---- | ------- | ------------------- | ------ | --------- | --------- | ------ |
| 10,000 | `load` | Before | 300 | 3.4 ms | 9.4 ms | 18.4 ms | 0% |
| 10,000 | `load` | Now | 300 | 1.6 ms | 5.0 ms | 6.8 ms | 0% |
| 10,000 | `max` | Before | 894 | 24.6 ms | 85.8 ms | 123.1 ms | 0% |
| 10,000 | `max` | Now | 3,868 | 7.7 ms | 16.4 ms | 22.1 ms | 0% |
| 10,000 | `update` | Now | 101 | 2.6 ms | 4.9 ms | 7.2 ms | 0% |
| 100,000 | `load` | Before | 292 | 14.5 ms | 420.5 ms | 835.3 ms | 0% |
| 100,000 | `load` | Now | 300 | 4.1 ms | 12.4 ms | 16.7 ms | 0% |
| 100,000 | `max` | Before | 397 | 72.1 ms | 170.0 ms | 229.5 ms | 0% |
| 100,000 | `max` | Now | 826 | 34.7 ms | 68.4 ms | 106.2 ms | 0% |
| 100,000 | `update` | Now | 101 | 4.8 ms | 14.2 ms | 36.1 ms | 0% |

With `max`, the current version answers 4.3 times as many searches with 10,000 places and 2.1 times as many with 100,000.

| Places | Loading a CSV file |
| ------ | ------------------ |
| 10,000 | 3 s |
| 100,000 | 12 s |
