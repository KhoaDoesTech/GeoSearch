# Load tests

[k6](https://k6.io) scripts that measure the search under load and show that changing data does not slow it down.
Install k6 with `winget install k6`, `brew install k6` or from
[its releases](https://grafana.com/docs/k6/latest/set-up/install-k6/). They only search your own places,
unless you set `SOURCES`.

## Run

Use a test server, not production. Turn the request limits off, because all requests come from one address. In the folder
of the project:

```bash
docker build -t geosearch-test .
docker run -d --name geosearch-test -p 18080:8080 \
  -e GEOSEARCH_API_REQUESTS_PER_MINUTE=0 -e GEOSEARCH_API_CHANGES_PER_MINUTE=0 \
  -v "$PWD/backend/import/samples/places-10000.csv:/app/import/places.csv:ro" geosearch-test
```

```bash
k6 run -e BASE_URL=http://localhost:18080 -e PROFILE=load load-tests/search.js
k6 run -e BASE_URL=http://localhost:18080 -e ALLOW_WRITES=true load-tests/update.js
docker rm -f geosearch-test     # afterwards
```

| `search.js` with | What it does                                                            | Passes when                                         |
| ---------------- | ----------------------------------------------------------------------- | --------------------------------------------------- |
| `PROFILE=smoke`  | 2 users for 15 s: does it work (default)                                | 95% under 100 ms, 99% under 250 ms, less than 0.1% failed |
| `PROFILE=load`   | `RATE` searches per second for 1 min, 300 by default                    | The same                                            |
| `PROFILE=stress` | 100 to 3,000 searches per second in 2 min, to find the limit            | Less than 0.1% failed                               |
| `PROFILE=max`    | `VUS` users without pauses for 30 s, 32 by default                      | Less than 0.1% failed                               |

`update.js` sends 100 searches per second while it adds and deletes 10 places again and again. It passes when 95% of the
searches take less than 150 ms and 95% of the changes less than 3 s.

Each search is made from the names and addresses of a places file: beginnings of names, whole names, names without accents,
with a typing error or with the province, and streets. Half of the partial ones have a position. Every run sends the same
ones. The answers are checked too: status, content, and that a whole name finds its place first. Set `-e ADMIN_KEY=<key>`
when `update.js` needs one, and `-e DATA=<file.csv>` when the server has other places than `places-10000.csv`: a CSV file with
the columns `Name`, `Address`, `Lat` and `Lng`, as a full path or relative to the folder `load-tests`.

With `-e SOURCES=dataset,vietmap`, both sources are searched. Never run this with the real VietMap, because it sends
thousands of searches: point `GEOSEARCH_VIETMAP_BASE_URL` of the test server to a program that answers in its place.

## Results

The chapter Test results of the [documentation](../docs/GeoSearch-Documentation.pdf) has the measured numbers.
