# Operation

This chapter is for the person who looks after the server: opening it to other people, watching it, and keeping the data safe. How to start, stop, update and remove it is in [Installation](installation-guide.md), for each way to run.

## Going live

Work through this list before other people can reach the server.

<!-- cols: 7 30 63 -->

| | Check | How |
|---|---|---|
| ☐ | An admin key is set | `GEOSEARCH_ADMIN_KEY` with a long random value. The change below must be refused with status 401 |
| ☐ | Traffic is encrypted | [HTTPS with a reverse proxy](#https-with-a-reverse-proxy). The port of GeoSearch itself is not reachable from outside |
| ☐ | Everyone may see the data | Searching needs no key, and every column of a place can be read by its id. If your data is not public, limit who can reach the server |
| ☐ | Secrets are protected | Only the service can read `.env`. It is not in version control or in a shared folder |
| ☐ | Only your own places are loaded | The command `status` shows how many. If you tried a sample, load your file with `import --replace` |
| ☐ | The limits fit | An application that calls for many users needs [more requests](configuration-reference.md#request-limits) |
| ☐ | The API reference is wanted | `GEOSEARCH_API_DOCS=false` hides it |
| ☐ | A backup runs | [Backup and restore](#backup-and-restore), and a restore was tried once |
| ☐ | The server is watched | The [readiness](#health) is checked every minute |

```bash title="Must answer with status 401. In PowerShell: curl.exe"
curl -i -X DELETE http://localhost:8080/api/v1/dataset/places/test
```

## Access from other computers

### Phones and other computers

1. Set `GEOSEARCH_ADMIN_KEY` in `.env` and start GeoSearch again. Without it, everyone in your network can change the data.
2. Find the address of the computer that runs GeoSearch: `ipconfig` on Windows, `hostname -I` on Linux, `ipconfig getifaddr en0` on macOS.
3. Let its firewall accept port 8080. If somebody pressed **Cancel** when Windows asked about Java, first delete the blocking rules for `java.exe` under **Windows Defender Firewall > Advanced settings > Inbound Rules**. If you have set `SERVER_ADDRESS=127.0.0.1`, or `HOST_ADDRESS=127.0.0.1` in `docker/.env`, remove that line: with it, only this computer reaches the server. On Windows, in PowerShell as administrator:

   ```powershell title="Open port 8080 in the firewall of Windows"
   New-NetFirewallRule -DisplayName GeoSearch -Direction Inbound `
       -Protocol TCP -LocalPort 8080 -Action Allow
   ```

4. Open that address with the port on the phone, for example `http://192.168.1.20:8080`. Both must be in the same network.

The button for the own position needs [HTTPS](#https-with-a-reverse-proxy). How to use the page there is shown in [On a phone](user-guide.md#on-a-phone).

### HTTPS with a reverse proxy

GeoSearch itself speaks HTTP. A reverse proxy such as Nginx adds HTTPS.

1. Put [geosearch.conf]({{repository}}/blob/main/packaging/nginx/geosearch.conf) into `/etc/nginx/conf.d/`. The downloads for Windows, Linux and macOS have it in the folder `nginx`. Replace the host name and the paths of the certificate.
2. Tell GeoSearch about the proxy and restart it:

   ```ini title=".env"
   SERVER_FORWARD_HEADERS_STRATEGY=native
   SERVER_ADDRESS=127.0.0.1
   GEOSEARCH_ADMIN_KEY=your-long-random-value
   ```

3. Run `sudo nginx -t && sudo systemctl reload nginx`. On Fedora and Red Hat, first run `sudo setsebool -P httpd_can_network_connect 1`, otherwise Nginx may not connect to GeoSearch and answers with 502.

With `SERVER_ADDRESS=127.0.0.1` nobody can go around the proxy. In the source code with Docker, write `HOST_ADDRESS=127.0.0.1` into `docker/.env` instead. When the proxy runs on another machine, write the private address of this machine there, such as `10.0.0.5`, and let the firewall allow only the proxy.

> [!WARNING]
> With Docker on Linux, `ufw` and `firewalld` do not protect the port, because Docker [opens it past them](https://docs.docker.com/engine/network/packet-filtering-firewalls/). Use the firewall of your network, or the chain `DOCKER-USER`.

For another proxy, transfer these points:

- **Overwrite** the header `X-Forwarded-For` with the address of the client. Otherwise clients can invent addresses and pass the request limits.
- Send `Host` and `X-Forwarded-Proto`.
- Do not limit the size of a request, pass it on while it arrives, and wait 30 minutes for an answer. Large files need this.
- Do not pass on `/actuator`. Health and metrics are for your own monitoring.

### Your own web page

This is for a web page that is not served by GeoSearch itself: the demo page on your own web server, or one that you wrote.

![A page on the address of the API, or on another one](images/hosting.svg)

**One address:** `geosearch.conf` has a commented block for this. For the demo page, unpack `geosearch-web-{{version}}.zip` on the proxy.

**Two addresses:** allow the address of the page on the server, otherwise browsers report a CORS error:

```ini title=".env"
GEOSEARCH_ALLOWED_ORIGINS=https://app.example.com
GEOSEARCH_ADMIN_KEY=your-long-random-value
```

The demo page has to be built with the address of the API, from the source code and with Node.js 22.12 or newer. Then publish `frontend/dist`, for example with `packaging/nginx/geosearch-page.conf`.

```bash title="Linux, macOS, Git Bash. In PowerShell, set $env:VITE_API_URL first"
cd frontend
npm ci
VITE_API_URL=https://api.example.com npm run build
```

## Daily operation

### Health

<!-- cols: 52 27 21 -->

| Address | Meaning | Use it for |
|---|---|---|
| `http://localhost:8080/actuator/health/liveness` | The program runs | Restarting it |
| `http://localhost:8080/actuator/health/readiness` | The data was read, searches work | Load balancers and monitoring |

Both answer with status 200, or 503 when it is not so. They need no key. A database that fails later does not change the readiness, because searches still work. Changes are then refused with status 502. When the last `sync` could not read the data, the command `status` says why and ends with an error code for scripts.

### Metrics

`http://localhost:8080/actuator/prometheus` has metrics for Prometheus. It needs the admin key when one is set, as `Authorization: Bearer`.

| Metric | Meaning |
|---|---|
| `geosearch_places` | Places that are searched |
| `geosearch_load_seconds_…`, `geosearch_vietmap_seconds_…` | Reading your data and calls of VietMap: how often, how long, with `outcome` success or error |
| `http_server_requests_seconds_…` | Requests by address and status |
| `jvm_memory_used_bytes` | Memory in use |

### Logs

| Way to run | Where |
|---|---|
| Docker | `docker compose logs -f app`, as JSON, at most 5 files of 10 MB |
| Download, JAR file | `logs/geosearch.log` in the folder of GeoSearch, kept for 14 days and at most 200 MB. Also its window, when it has one, and with a [service of Linux](installation-guide.md#start-automatically-with-linux) `journalctl -u geosearch` |
| Source code without Docker | `backend/logs/geosearch.log`, and its terminal |

The `request_id` of an error finds all messages of that request. Texts that users search for are never written to the log.

### Several servers

Give all servers behind a load balancer the same PostgreSQL. Each one keeps the places in its own memory, so run `sync` on **each** server after a change. Each one counts the request limits on its own.

> [!IMPORTANT]
> Without a database, a place that is added on the page is saved only on the server that received it.

### Backup and restore

Back up `.env`, the folder `import`, and your `synonyms.txt` when you changed it. Places that were added on the page or through the API are in your PostgreSQL, or without one in `data/places.json`. This file is always complete and can be copied while the server runs. With Docker it is in a volume:

```bash title="Backup with Docker"
docker compose cp app:/app/data/places.json places-backup.json
```

To restore, import the file while the server runs. This replaces all places that were added on the page or through the API:

```bash title="Restore. Windows: .\geosearch.cmd, JAR file: java -jar geosearch-{{version}}.jar"
./geosearch.sh import --replace places-backup.json
```

```bash title="Restore, with Docker. In PowerShell: cmd /c 'docker compose …'"
docker compose exec -T app geosearch import --replace - < places-backup.json
```

The [PostgreSQL in Docker](data-guide.md#postgresql-in-docker) has its own backup. Run this in the folder `docker`:

```bash title="Backup of the PostgreSQL in Docker"
docker compose exec db pg_dump -U geosearch -Fc -t places -f places.dump geosearch
docker compose cp db:places.dump places.dump
```

```bash title="Restore of the PostgreSQL in Docker"
docker compose cp places.dump db:places.dump
docker compose exec db pg_restore -U geosearch -d geosearch --clean --if-exists places.dump
docker compose exec app geosearch sync
```

## Troubleshooting

Run the command `check` first. When the server runs, `status` shows what is wrong with the data. See also the [error codes](api-reference.md#error-codes) of the API, the messages about [data files](data-guide.md#when-data-is-refused) and those of the [commands](command-line-reference.md#messages).

For help, write to {{support}}. Include the version, what you did, and the `request_id` or the log lines around the problem. Do not send keys or passwords.

<!-- cols: 38 62 -->

| What you see | What to do |
|---|---|
| `Port 8080 was already in use` | [Stop the server that you cannot find](installation-guide.md#stop-a-server-that-you-cannot-find), or set `GEOSEARCH_PORT` to another port. A second GeoSearch on the same computer also needs a folder of its own in `GEOSEARCH_DATA_DIR` |
| The window closes, or the container restarts again and again | Read the last lines of the log. They name a wrong setting |
| `Another program changed the places saved on the server` | Two servers use the same data folder. Stop one and start the other again, or give each its own `GEOSEARCH_DATA_DIR` |
| Readiness is `OUT_OF_SERVICE` | The files or the database were not read yet. `status` shows the reason |
| `The database cannot be reached` | Check host name, port and firewall. In a container, `localhost` is the container itself: use `host.docker.internal` |
| `The database rejects the user or the password` | Check both, and [encode special characters](configuration-reference.md#data) |
| The container stops while it loads data, or `DATA_TOO_LARGE` | Give it more [memory](installation-guide.md#requirements) |
| No results of VietMap | Run `check --vietmap`. With `VietMap blocked the request`, the key is not the **Services** key or its quota is used up, see [VietMap key](installation-guide.md#vietmap-key) |
| A phone does not reach the server | See [Phones and other computers](#phones-and-other-computers) |
| Status 429 for many users at once | Behind a proxy, set `SERVER_FORWARD_HEADERS_STRATEGY=native`. Otherwise all users count as one |
| A file `places.json.broken-…` appears | Some saved places could not be read, and this is a copy of them. The page and `sync_error` say so until the next change. Restore a backup, or correct the copy and import it |
