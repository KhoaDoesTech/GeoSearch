# Settings

## How settings work

Every setting is optional. GeoSearch starts without any of them.

1. Copy `.env.example` to `.env`, to the place in the table below.
2. Change the values you need. The others are the defaults and can stay.
3. Run the command `check`. It [finds wrong settings](command-line-reference.md#check).
4. Start GeoSearch again. With Docker, run `docker compose up -d`.

```ini title=".env"
# A line that starts with # is a comment.
GEOSEARCH_PORT=9090
GEOSEARCH_ADMIN_KEY='a value with a space, # or $ goes into single quotes'
```

<!-- cols: 40 60 -->

| You use | `.env` belongs |
|---|---|
| A download | Beside `geosearch.cmd` or `geosearch.sh` |
| The JAR file | Into the folder in which you start it |
| Docker | Beside `docker-compose.yml` |
| The source code, or only its folder `backend` | Into the folder `backend`, where `.env.example` is too |

In the source code, `.env` in the main folder is the one of Docker. Without a `backend/.env`, the start scripts read it too, because it was the place of the settings before.

### Which value counts

![Where GeoSearch looks for the value of a setting](images/settings-order.svg)

- An empty value counts as not set. Only `GEOSEARCH_IMPORT_PATH`, `GEOSEARCH_DATA_DIR` and `LOGGING_FILE_NAME` can be empty on purpose, which turns them off.
- Docker Compose passes `.env` to the container as environment variables. There, the file wins over secrets, and variables of the machine itself do not reach GeoSearch.

### Secrets

Docker and Kubernetes can give keys and passwords to a container as files. Mount them in `/run/secrets`, each named exactly like its setting, and leave the setting out of `.env`.

```yaml title="docker-compose.override.yml, beside docker-compose.yml"
services:
  app:
    secrets:
      - GEOSEARCH_ADMIN_KEY

secrets:
  GEOSEARCH_ADMIN_KEY:
    file: ./secrets/admin-key.txt
```

The user of the container has no administrator rights and must be able to read the file.

## Which settings you need

| Situation | Settings |
|---|---|
| Results of VietMap too | `VIETMAP_API_KEY` |
| Other people, or [your phone](deployment-guide.md#phones-and-other-computers), can reach the server | `GEOSEARCH_ADMIN_KEY`, and with Docker `GEOSEARCH_VERSION` |
| [Behind a reverse proxy](deployment-guide.md#https-with-a-reverse-proxy) on the same machine | `SERVER_FORWARD_HEADERS_STRATEGY=native`, `SERVER_ADDRESS=127.0.0.1` |
| Your own server calls the API for all its users | A higher `GEOSEARCH_API_REQUESTS_PER_MINUTE` |
| [Page on another address](deployment-guide.md#page-hosted-separately) | `GEOSEARCH_ALLOWED_ORIGINS` |
| [Your own PostgreSQL](deployment-guide.md#your-own-postgresql) | `GEOSEARCH_DATABASE_URL` |

## All settings

`.env.example` lists them in the same order. Only `SPRING_PROFILES_ACTIVE` and `JAVA_TOOL_OPTIONS` are not in it, see [Logging and Java](#logging-and-java). `VITE_API_URL` belongs in `frontend/.env.local`.

### VietMap

<!-- cols: 37 15 48 -->

| Setting | Default | Meaning |
|---|---|---|
| `VIETMAP_API_KEY` | empty | Your **Services** key of VietMap. [How to register](deployment-guide.md#vietmap-key) for it. Empty: only your own places are searched |
| `GEOSEARCH_VIETMAP_BASE_URL` | VietMap | <https://maps.vietmap.vn>. Change it only when your network reaches VietMap through a gateway of your own |
| `GEOSEARCH_VIETMAP_TIMEOUT` | `3s` | Longest wait for VietMap, at least `100ms`. After that, your own places are returned alone |

### Server

<!-- cols: 37 15 48 -->

| Setting | Default | Meaning |
|---|---|---|
| `GEOSEARCH_PORT` | `8080` | Port of the page and the API. With Docker, the port of the machine |
| `SERVER_ADDRESS` | empty | IP address of this machine to listen on. Empty: all. `127.0.0.1`: only programs on this machine, such as a reverse proxy |
| `GEOSEARCH_WEB_ENABLED` | `true` | `false`: without the demo page. The API works as before |
| `GEOSEARCH_API_DOCS` | `true` | `false`: hides the API reference <http://localhost:8080/scalar> and its description <http://localhost:8080/openapi> |
| `SERVER_FORWARD_HEADERS_STRATEGY` | `none` | `native`: takes the address of a client from the reverse proxy |

> [!WARNING]
> Use `native` only behind a proxy that overwrites the header `X-Forwarded-For`. Otherwise clients can invent addresses and pass the request limits.

### Security

<!-- cols: 37 15 48 -->

| Setting | Default | Meaning |
|---|---|---|
| `GEOSEARCH_ADMIN_KEY` | empty | Key to add, change and delete places and to read the metrics. Use a long random value, such as the output of `openssl rand -hex 32`. Searching needs no key. **Empty: everyone who can reach the server can change its data** |
| `GEOSEARCH_ALLOWED_ORIGINS` | empty | Web sites whose pages may call the API from a browser, such as `https://app.example.com`. Separate several by commas. With the port if it is not the usual one, without a path or `/` at the end. Empty: only the page of the server itself |

### Data

<!-- cols: 37 15 48 -->

| Setting | Default | Meaning |
|---|---|---|
| `GEOSEARCH_IMPORT_PATH` | `import` | Folder whose `.xlsx`, `.csv` and `.json` files are read, or one such file. Its subfolders are not read, and it is never written. Empty: none. With Docker, change `volumes` in `docker-compose.yml` instead |
| `GEOSEARCH_DATA_DIR` | `data` | Folder for places added on the page or through the API when there is no database. **Empty: they are lost when the server stops.** With Docker, always the volume `app-data` |
| `GEOSEARCH_MAX_UPLOAD_SIZE` | `50MB` | Largest file or JSON body, from `1KB` to below `2GB`, always with the unit. 50 MB is about 300,000 places. Raise the limit of a reverse proxy too |
| `GEOSEARCH_DATABASE_URL` | empty | PostgreSQL with the [table of your places](data-guide.md#database-table): `postgresql://user:password@host:5432/database`. Options such as `?sslmode=require` can follow |

In the password of the database, write `%25` for `%`, `%40` for `@`, `%23` for `#`, `%24` for `$`, `%2F` for `/`, `%3A` for `:` and `%3F` for `?`.

### Ranking

Each weight, from 0 to 1,000, says how much a signal counts compared with the others. 0 turns it off. Try other values on the demo page first: there they only count for your own searches.

<!-- cols: 41 11 48 -->

| Setting | Default | A higher value prefers places |
|---|---|---|
| `GEOSEARCH_WEIGHTS_TEXT` | `0.40` | with more of the typed words. Must be more than 0 |
| `GEOSEARCH_WEIGHTS_PHRASE` | `0.30` | with the words side by side, in the typed order |
| `GEOSEARCH_WEIGHTS_DISTANCE` | `0.50` | near the user, when the search sends a position |
| `GEOSEARCH_WEIGHTS_REGION` | `0.20` | in the wanted area, when the search sends one |
| `GEOSEARCH_WEIGHTS_EXACT` | `0.20` | whose whole name was typed |
| `GEOSEARCH_WEIGHTS_HALF_DISTANCE_KM` | `10` | Not a weight: the distance in km at which nearness counts half. Lower it for one city, raise it for the whole country |

### Request limits

The limits count for each network address. Above them, requests get status 429 until they may continue. 0 means no limit.

<!-- cols: 37 15 48 -->

| Setting | Default | Meaning |
|---|---|---|
| `GEOSEARCH_API_REQUESTS_PER_MINUTE` | `1200` | Raise it when many users share one address, or when your own server calls the API for them. Use 0 only when nobody else can reach the server |
| `GEOSEARCH_API_CHANGES_PER_MINUTE` | `60` | Requests that change data. Sending many places in one request is faster than raising it |

### Logging and Java

<!-- cols: 30 22 48 -->

| Setting | Default | Meaning |
|---|---|---|
| `LOGGING_FILE_NAME` | `logs/geosearch.log` | Log file, besides the console. Empty: console only, as always with Docker |
| `SPRING_PROFILES_ACTIVE` | empty | `prod`: the log is JSON (Elastic Common Schema), as always with Docker |
| `JAVA_TOOL_OPTIONS` | empty | Options for Java, such as its memory or a company proxy on the way to VietMap. With the download and the JAR file, set it as a variable of the system, because `.env` is read too late for it |

```bash title="4 GB of memory and a company proxy"
JAVA_TOOL_OPTIONS="-Xmx4g -Dhttps.proxyHost=proxy.example.com -Dhttps.proxyPort=3128"
```

### Docker Compose

<!-- cols: 30 22 48 -->

| Setting | Default | Meaning |
|---|---|---|
| `GEOSEARCH_VERSION` | `latest` | Image of a release: `{{version}}`, or `{{version}}-server` without the demo page. Set it on every server, so that an update only happens when you want it |
| `COMPOSE_PROFILES` | empty | `db`: also starts the [PostgreSQL of the source code](deployment-guide.md#your-own-postgresql) |
| `POSTGRES_PASSWORD` | empty | Password of that PostgreSQL. It counts only when the database starts for the first time |

### Development

Only for people who work on the source code.

<!-- cols: 30 22 48 -->

| Setting | Default | Meaning |
|---|---|---|
| `BACKEND_PORT` | `GEOSEARCH_PORT` | Port of the server with `start.sh` and `start.ps1`. `-BackendPort` of `start.ps1` counts first |
| `FRONTEND_PORT` | `5173` | Port of the page with `start.sh` and `start.ps1`. `-FrontendPort` of `start.ps1` counts first |
| `POSTGRES_PORT` | `5432` | Port of the database with sample places |
| `VITE_API_URL` | empty | Address of the API that is built into a [page hosted separately](deployment-guide.md#page-hosted-separately) |
