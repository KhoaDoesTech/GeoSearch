# Installation and operation

GeoSearch starts without any setting, account or database, and without places: you load your own, or a sample to try it.

![Which way to run fits](images/choose-way.svg)

> [!IMPORTANT]
> Before other people can reach the server, work through [Going live](#going-live). Without an admin key, everyone who can reach the server can change your data.

## Platforms and requirements

### Platforms

<!-- cols: 34 66 -->

| You have | Way |
|---|---|
| Windows 10, Windows Server 2019 or newer | [Download](#download) `windows-x64`. Windows on ARM: the same download or the JAR file, which we have not tested there |
| Linux with glibc, such as Ubuntu or Debian | [Download](#download) `linux-x64`, or `linux-arm64` for ARM processors |
| macOS 13 or newer | [Download](#download) `macos-arm64` for Apple silicon (M1 and later), `macos-x64` for Intel |
| Docker | [Docker image](#docker) for x86 and ARM |
| Any other system with Java 21 | [JAR file](#jar-file) |
| iPhone, iPad, Android | The page of your server [in the browser](#phones-and-other-computers) |
| Your own app or program, in any language | The [API](integration-guide.md) of your server |

### Requirements

<!-- cols: 22 78 -->

| Item | Requirement |
|---|---|
| Software | Download: none, Java is included. Docker: Compose 2.24 or newer. JAR file: Java 21 |
| Computer | 2 cores and 1 GB of disk, plus your data |
| Free memory | 1 GB for 10,000 places, 2 GB for 100,000, 4 GB for 300,000. GeoSearch uses at most 75% of the memory |
| Network | Incoming: port 8080, can be changed. Outgoing: HTTPS to `maps.vietmap.vn`, only with a VietMap key |

## Install

### Files of a release

They are on [{{repository}}/releases]({{repository}}/releases).

<!-- cols: 46 54 -->

| File | Content |
|---|---|
| `geosearch-{{version}}-windows-x64.zip`, `…-linux-x64.tar.gz`, `…-linux-arm64.tar.gz`, `…-macos-arm64.tar.gz`, `…-macos-x64.tar.gz` | The download: server, demo page, Java, samples, documents |
| `geosearch-{{version}}.jar` | Server and demo page |
| `geosearch-server-{{version}}.jar` | The server alone: API and commands |
| `geosearch-web-{{version}}.zip` | The demo page as static files |
| `docker-compose.yml` | Starts the Docker image |
| `openapi.json`, `geosearch.postman_collection.json` | The API, for tools and for Postman |
| `SHA256SUMS` | Checksums. Compare them with `Get-FileHash <file>` in PowerShell, `sha256sum <file>` on Linux or `shasum -a 256 <file>` on macOS |

The Docker image is `{{image}}`. The tags `{{version}}` and `latest` include the demo page, `{{version}}-server` and `server` do not.

### Download

![First start of the download](images/first-start.svg)

- **Windows:** unpack it into a path with English letters only, such as `C:\GeoSearch`. Java does not start from a folder such as `Tải về`.
- **Linux and macOS:** run these commands in a terminal, with the name of your file:

  ```bash
  tar -xzf geosearch-{{version}}-macos-arm64.tar.gz
  cd geosearch-{{version}}-macos-arm64
  ./geosearch.sh
  ```

- **macOS blocks the first start,** because the download is not notarized by Apple. Open **System Settings > Privacy & Security**, press **Open Anyway** and start it again. Apple [explains the steps](https://support.apple.com/en-us/102445).

The server has no places yet. Load the sample `import/samples/places-basic.xlsx` on the page, or in a second terminal:

```bash title="Windows: .\geosearch.cmd instead of ./geosearch.sh"
./geosearch.sh import import/samples/places-basic.xlsx
```

Ctrl+C stops the server. To change a setting, copy `.env.example` to `.env`, edit it and start again.

![What is in the folder](images/folder.svg)

### Docker

1. Create an empty folder with the file `docker-compose.yml` of the release and a folder `import` for your data files.
2. Put your settings beside it. The chapter [Settings](configuration-reference.md) has all of them:

   ```ini title=".env"
   GEOSEARCH_VERSION={{version}}
   GEOSEARCH_ADMIN_KEY=your-long-random-value
   VIETMAP_API_KEY=your-key
   ```

3. Run `docker compose up -d`, also after each change of `.env`. Then open <http://localhost:8080>.

For the server without the demo page, set `GEOSEARCH_VERSION={{version}}-server`. The container starts again by itself after a crash or a reboot. Places that are added on the page or through the API are kept in the volume `app-data`.

> [!WARNING]
> `docker compose down -v` deletes the volume with these places. Without `-v` they stay.

### JAR file

With Java 21 of your own, one file is enough. Take `geosearch-server-{{version}}.jar` for the server without the demo page:

```bash
java -XX:MaxRAMPercentage=75 -jar geosearch-{{version}}.jar
```

It uses `.env`, `import` and `data` in the folder in which it is started.

### Source code

With Docker you need nothing else. The settings are in `.env` beside `docker-compose.yml`, copied from `backend/.env.example`, and your data files in `backend/import`.

```bash
git clone {{repository}}.git
cd GeoSearch
docker compose up -d --build
```

For the API alone, with a JDK 21 or newer and without Docker or Node.js, the folder `backend` is enough. You can copy it out of the project. Its settings are in `backend/.env`:

```bash
cd backend
sh ./mvnw -q package -Dmaven.test.skip=true     # Windows: .\mvnw.cmd -q package "-Dmaven.test.skip=true"
java -jar target/geosearch.jar
```

To change the program itself, read the chapter [Architecture](architecture.md).

### Check the installation

<!-- cols: 56 44 -->

| Open | You see |
|---|---|
| <http://localhost:8080> | The demo page. The server alone answers with 404 |
| <http://localhost:8080/scalar> | The API reference, to try requests |
| <http://localhost:8080/actuator/health/readiness> | `{"status":"UP"}`: the data was read and searches work |

The log names the first two addresses after each start. When something is wrong, the command `check` says what to repair. The chapter [Commands](command-line-reference.md) shows how to call the commands in each way to run.

## Connect your data

The chapter [Your data](data-guide.md) describes the columns and the formats.

### Import folder

1. Copy your files into the folder `import`. Subfolders, such as `samples`, are not read.
2. Restart, or run the command `sync`. A scheduled job that exports files runs `sync` at its end.

> [!TIP]
> Let a job write to a name such as `places.tmp` and rename it to `places.csv` when it is complete. A file that is still being written is then never read.

### Your own PostgreSQL

1. Create the [table](data-guide.md#database-table) `places`, or a view with that name, and a user. For searching, `SELECT` is enough:

   ```sql
   CREATE ROLE geosearch LOGIN PASSWORD 'choose-a-password';
   GRANT SELECT, INSERT, UPDATE, DELETE ON places TO geosearch;
   ```

2. Set the address and restart. Over a network, add `?sslmode=require`:

   ```ini title=".env"
   GEOSEARCH_DATABASE_URL=postgresql://geosearch:password@db.example.com:5432/shop
   ```

From a container, a database on the same machine has the host name `host.docker.internal`.

<!-- cols: 38 62 -->

| Case | What happens |
|---|---|
| Places were added before there was a database | `data/places.json` is no longer read, and the log says so. Import it once: `import data/places.json`. Then delete it |
| The database is not up yet when GeoSearch starts | It tries again until the database answers. Until then readiness is `OUT_OF_SERVICE` and only VietMap is searched |
| The database fails later | Searches continue with the places in memory. Changes are refused with 502 and nothing is saved elsewhere |
| Rows are changed directly in the database | They are searched after `sync` |
| The user may only read | Searches work, changes are refused with 409 |
| Rows without id, name or position | They are skipped, and the others are searched. `check` tells how many and shows the first 5 |

The source code includes a PostgreSQL for Docker with the table already created. It is only reachable from GeoSearch:

```ini title=".env"
COMPOSE_PROFILES=db
POSTGRES_PASSWORD=choose-letters-and-digits
GEOSEARCH_DATABASE_URL=postgresql://geosearch:choose-letters-and-digits@db:5432/geosearch
```

### VietMap key

With a key of your own, the results of VietMap are in the same list as your places. VietMap gives a free quota. The [price list]({{pricing}}) has the current numbers.

1. Fill in the form on <{{register}}>. A private person writes "Individual" as the company.
2. Open the link in the e-mail within 24 hours. If there is no e-mail, look into the spam folder.
3. A second e-mail brings two keys:

   | Key | For GeoSearch |
   |---|---|
   | **Services** | **Take this one** |
   | **Tilemap** | Does not work: it is only for showing maps, and VietMap answers with status 423 |

4. Write it into `.env` and start GeoSearch again:

   ```ini title=".env"
   VIETMAP_API_KEY=your-services-key
   ```

5. Run the command `check --vietmap`. It sends one search to VietMap and must print `The key works`.

Keep the key on the server, never in a page or an app. More about the sign-up is in the [documentation of VietMap](https://maps.vietmap.vn/docs/map-api/console/register-api-key/).

## HTTPS and web pages

### Phones and other computers

1. Set `GEOSEARCH_ADMIN_KEY` in `.env` and start GeoSearch again. Without it, everyone in your network can change the data.
2. Find the address of the computer that runs GeoSearch: `ipconfig` on Windows, `hostname -I` on Linux, `ipconfig getifaddr en0` on macOS.
3. Let its firewall accept port 8080. A container that was started with `-p 127.0.0.1:8080:8080` needs `-p 8080:8080` instead. On Windows, in PowerShell as administrator:

   ```powershell
   New-NetFirewallRule -DisplayName GeoSearch -Direction Inbound `
       -Protocol TCP -LocalPort 8080 -Action Allow
   ```

4. Open that address with the port on the phone, for example `http://192.168.1.20:8080`. Both must be in the same network.

The button for the own position needs [HTTPS](#https-with-a-reverse-proxy). How to use the page there is shown in [On a phone](user-guide.md#on-a-phone).

### HTTPS with a reverse proxy

GeoSearch itself speaks HTTP. A reverse proxy such as Nginx adds HTTPS.

1. Copy `nginx/geosearch.conf` of the download, `packaging/nginx/geosearch.conf` in the source code, to `/etc/nginx/conf.d/`. Replace the host name and the paths of the certificate.
2. Tell GeoSearch about the proxy and restart it:

   ```ini title=".env"
   SERVER_FORWARD_HEADERS_STRATEGY=native
   SERVER_ADDRESS=127.0.0.1
   GEOSEARCH_ADMIN_KEY=your-long-random-value
   ```

3. Run `sudo nginx -t && sudo systemctl reload nginx`.

With `SERVER_ADDRESS=127.0.0.1` nobody can go around the proxy. When the proxy runs on another machine, leave it out and let the firewall allow only the proxy.

For another proxy, transfer these points:

- **Overwrite** the header `X-Forwarded-For` with the address of the client. Otherwise clients can invent addresses and pass the request limits.
- Send `Host` and `X-Forwarded-Proto`.
- Allow bodies as large as `GEOSEARCH_MAX_UPLOAD_SIZE`, and wait 5 minutes for an answer.
- Do not pass on `/actuator`. Health and metrics are for your own monitoring.

### Your own web page

This is for a web page that is not served by GeoSearch itself: the demo page on your own web server, or one that you wrote.

![A page on the address of the API, or on another one](images/hosting.svg)

**One address:** `geosearch.conf` has a commented block for this. For the demo page, unpack `geosearch-web-{{version}}.zip` on the proxy.

### Page hosted separately

**Two addresses:** allow the page on the server, otherwise browsers report a CORS error:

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

## Run it as a service

This is for the download. With Docker, the container already starts with the machine.

### Linux

1. Create a user and unpack the download to `/opt/geosearch`:

   ```bash
   sudo useradd --system --home-dir /opt/geosearch --shell /usr/sbin/nologin geosearch
   sudo mkdir -p /opt/geosearch
   sudo tar -xzf geosearch-{{version}}-linux-x64.tar.gz -C /opt/geosearch --strip-components=1
   sudo chown -R geosearch:geosearch /opt/geosearch
   ```

2. Save this file:

   ```ini title="/etc/systemd/system/geosearch.service"
   [Unit]
   Description=GeoSearch
   After=network-online.target
   Wants=network-online.target

   [Service]
   User=geosearch
   WorkingDirectory=/opt/geosearch
   ExecStart=/opt/geosearch/geosearch.sh
   SuccessExitStatus=143
   Restart=on-failure
   TimeoutStopSec=40
   NoNewPrivileges=true
   PrivateTmp=true
   ProtectSystem=strict
   ReadWritePaths=/opt/geosearch

   [Install]
   WantedBy=multi-user.target
   ```

3. Protect the settings, if there are any, and start the service:

   ```bash
   sudo chown geosearch:geosearch /opt/geosearch/.env
   sudo chmod 600 /opt/geosearch/.env
   sudo systemctl daemon-reload
   sudo systemctl enable --now geosearch
   ```

`journalctl -u geosearch` shows the messages.

### Windows

Unpack the download to `C:\GeoSearch`, then run this in PowerShell **as administrator**. The task starts with the machine, under the account **Local Service** (`S-1-5-19`), which has few rights.

```powershell
# Only administrators may change GeoSearch or read its settings. The service account
# may read them, and write the data and the logs.
icacls C:\GeoSearch /inheritance:r /grant '*S-1-5-32-544:(OI)(CI)F' `
    '*S-1-5-18:(OI)(CI)F' '*S-1-5-19:(OI)(CI)RX'
foreach ($folder in 'data', 'logs') {
    New-Item -ItemType Directory -Force "C:\GeoSearch\$folder"
    icacls "C:\GeoSearch\$folder" /grant '*S-1-5-19:(OI)(CI)M'
}
$action = New-ScheduledTaskAction -WorkingDirectory 'C:\GeoSearch' `
    -Execute 'C:\GeoSearch\runtime\bin\java.exe' `
    -Argument ('-XX:MaxRAMPercentage=75 -XX:+UseStringDeduplication ' +
        '-XX:+ExitOnOutOfMemoryError -jar geosearch.jar')
$trigger = New-ScheduledTaskTrigger -AtStartup
$account = New-ScheduledTaskPrincipal -UserId 'S-1-5-19' -LogonType ServiceAccount
$settings = New-ScheduledTaskSettingsSet -ExecutionTimeLimit 0 -RestartCount 3 `
    -RestartInterval (New-TimeSpan -Minutes 1) -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries
Register-ScheduledTask -TaskName GeoSearch -Action $action -Trigger $trigger `
    -Principal $account -Settings $settings
Start-ScheduledTask -TaskName GeoSearch
```

`Stop-ScheduledTask -TaskName GeoSearch` stops it. Messages are in `C:\GeoSearch\logs\geosearch.log`. To let other computers connect without a proxy on this machine, open the port in the [firewall](#phones-and-other-computers).

### macOS

1. Unpack the download to `/opt/geosearch` and start it once by hand, so that macOS allows it:

   ```bash
   sudo mkdir -p /opt/geosearch
   sudo tar -xzf geosearch-{{version}}-macos-arm64.tar.gz -C /opt/geosearch --strip-components=1
   sudo chown -R "$(whoami)" /opt/geosearch
   /opt/geosearch/geosearch.sh
   ```

2. Stop it with Ctrl+C and save this file with your user name:

   ```xml title="/Library/LaunchDaemons/geosearch.plist"
   <?xml version="1.0" encoding="UTF-8"?>
   <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN"
     "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
   <plist version="1.0">
   <dict>
     <key>Label</key><string>geosearch</string>
     <key>UserName</key><string>your-user-name</string>
     <key>ProgramArguments</key>
     <array><string>/opt/geosearch/geosearch.sh</string></array>
     <key>RunAtLoad</key><true/>
     <key>KeepAlive</key><true/>
   </dict>
   </plist>
   ```

3. Start it. From now on it starts with the machine:

   ```bash
   sudo chown root:wheel /Library/LaunchDaemons/geosearch.plist
   sudo launchctl bootstrap system /Library/LaunchDaemons/geosearch.plist
   ```

`sudo launchctl bootout system/geosearch` stops it. Messages are in `/opt/geosearch/logs/geosearch.log`.

## Going live

Work through this list before other people can reach the server.

<!-- cols: 7 30 63 -->

| | Check | How |
|---|---|---|
| ☐ | An admin key is set | `GEOSEARCH_ADMIN_KEY` with a long random value. The change below must be refused with status 401 |
| ☐ | Traffic is encrypted | [HTTPS with a reverse proxy](#https-with-a-reverse-proxy). The port of GeoSearch itself is not reachable from outside |
| ☐ | Everyone may see the data | Searching needs no key, and results contain every column. If your data is not public, limit who can reach the server |
| ☐ | Secrets are protected | Only the service can read `.env`. It is not in version control or in a shared folder |
| ☐ | Only your own places are loaded | The command `status` shows how many. If you tried a sample, load your file with `import --replace` |
| ☐ | The limits fit | An application that calls for many users needs [more requests](configuration-reference.md#request-limits) |
| ☐ | The API reference is wanted | `GEOSEARCH_API_DOCS=false` hides it |
| ☐ | A backup runs | [Backup and restore](#backup-and-restore), and a restore was tried once |
| ☐ | The server is watched | The [readiness](#health) is checked every minute |

```bash title="Must answer with status 401"
curl -i -X DELETE http://localhost:8080/api/v1/dataset/places/test
```

## Operation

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
| Download | Console and `logs/geosearch.log`, kept for 14 days and at most 200 MB |

The `request_id` of an error finds all messages of that request. Texts that users search for are never written to the log.

### Several servers

Give all servers behind a load balancer the same PostgreSQL. Each one keeps the places in its own memory, so run `sync` on **each** server after a change. Each one counts the request limits on its own.

> [!IMPORTANT]
> Without a database, a place that is added on the page is saved only on the server that received it.

## Backup, update, uninstall

### Backup and restore

Back up `.env` and the folder `import`. Places that were added on the page or through the API are in your PostgreSQL, or without one in `data/places.json`. This file is always complete and can be copied while the server runs. With Docker it is in a volume:

```bash title="Backup with Docker"
docker compose cp app:/app/data/places.json places-backup.json
```

To restore, import the file while the server runs. This replaces all places that were added on the page or through the API:

```bash title="Restore, on Linux and macOS"
./geosearch.sh import --replace places-backup.json
```

```bash title="Restore, with Docker. In PowerShell: cmd /c 'docker compose …'"
docker compose exec -T app geosearch import --replace - < places-backup.json
```

### Update

Read the release notes and make a backup first.

- **Download:** unpack the new version into a new folder and stop the old one. Copy `import`, `data` and `.env` over and start the new version. To go back, start the old folder again. Places that were changed in the meantime are only in the new one.
- **Docker:** change `GEOSEARCH_VERSION` in `.env`, then run `docker compose pull` and `docker compose up -d`. The data stays in its volume. To go back, set the old version.
- **Source code:** run `git pull`, then `docker compose up -d --build`, or the start script when you do not use Docker.

### Uninstall

Stop GeoSearch and delete its folder. It writes nothing outside of it. Before that, remove what you set up:

| Way to run | Remove |
|---|---|
| Linux service | `sudo systemctl disable --now geosearch`, then the file `/etc/systemd/system/geosearch.service` and the user `geosearch` |
| macOS service | `sudo launchctl bootout system/geosearch`, then the file `/Library/LaunchDaemons/geosearch.plist` |
| Windows task | `Unregister-ScheduledTask -TaskName GeoSearch`, and the firewall rule |
| Docker | `docker compose down -v --rmi all`. **This also deletes the saved places** |

## Troubleshooting

Run the command `check` first. When the server runs, `status` shows what is wrong with the data. See also the [error codes](api-reference.md#error-codes) of the API, the messages about [data files](data-guide.md#when-data-is-refused) and those of the [commands](command-line-reference.md#messages).

For help, write to {{support}}. Include the version, what you did, and the `request_id` or the log lines around the problem. Do not send keys or passwords.

<!-- cols: 38 62 -->

| What you see | What to do |
|---|---|
| macOS says that it cannot check the program | Allow it, see [Download](#download) |
| `Port 8080 was already in use` | Set `GEOSEARCH_PORT` to another port |
| The window closes, or the container restarts again and again | Read the last lines of the log. They name a wrong setting |
| Readiness is `OUT_OF_SERVICE` | The files or the database were not read yet. `status` shows the reason |
| `The database cannot be reached` | Check host name, port and firewall. In a container, `localhost` is the container itself: use `host.docker.internal` |
| `The database rejects the user or the password` | Check both, and [encode special characters](configuration-reference.md#data) |
| The container stops while it loads data, or `DATA_TOO_LARGE` | Give it more [memory](#requirements) |
| No results of VietMap | Run `check --vietmap`. With `VietMap blocked the request`, the key is not the **Services** key or its quota is used up, see [VietMap key](#vietmap-key) |
| A phone does not reach the server | See [Phones and other computers](#phones-and-other-computers) |
| Status 429 for many users at once | Behind a proxy, set `SERVER_FORWARD_HEADERS_STRATEGY=native`. Otherwise all users count as one |
| A file `places.json.broken-…` appears | Some saved places could not be read, and this is a copy of them. The page and `sync_error` say so until the next change. Restore a backup, or correct the copy and import it |
