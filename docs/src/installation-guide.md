# Installation

GeoSearch starts without any setting, account or database. It has no places at first: you load your own, or a sample to try it.

## Choose a way

Choose one way and read only its section. It has everything for this way: how to install, start, stop, update and remove GeoSearch.

<!-- cols: 21 43 36 -->

| Way | Choose it for | You need |
|---|---|---|
| [Windows](#windows) | A computer or server with Windows | Nothing, Java is included |
| [Linux](#linux) | A computer or server with Linux | Nothing, Java is included |
| [macOS](#macos) | A Mac | Nothing, Java is included |
| [Docker image](#docker-image) | A server that already runs containers | Docker with Compose 2.24 or newer |
| [JAR file](#jar-file) | Another system, or a Java of your own | Java 21 or newer |
| [Source code](#source-code) | Changing GeoSearch, or building it yourself | Docker, or a JDK 21 and Node.js |

Before an update, read the [release notes]({{repository}}/releases) and [back up](deployment-guide.md#backup-and-restore) your data. To go back, start the old version again.

Phones and tablets need no installation: they [open the page](deployment-guide.md#phones-and-other-computers) of your server in the browser.

If GeoSearch only serves your own application or your own web page, the server alone is enough. The Docker image and the JAR file also exist without the demo page, and everywhere `GEOSEARCH_WEB_ENABLED=false` turns it off.

## Requirements

<!-- cols: 22 78 -->

| Item | Requirement |
|---|---|
| Computer | 2 cores and 1 GB of disk, plus your data |
| Free memory | 1 GB for 10,000 places, 2 GB for 100,000, 4 GB for 300,000. GeoSearch uses at most 75% of the memory of the computer or of Docker, and a [JAR file](#jar-file) a quarter. [`JAVA_TOOL_OPTIONS`](configuration-reference.md#logging-and-java) sets a fixed amount |
| Network | Incoming: port 8080, which can be changed. Outgoing: HTTPS to `maps.vietmap.vn`, only with a VietMap key |

<!-- pagebreak -->

## Windows

For Windows 10, Windows 11 and Windows Server 2019 or newer.

### Install on Windows

1. Download [geosearch-{{version}}-windows-x64.zip]({{repository}}/releases/download/v{{version}}/geosearch-{{version}}-windows-x64.zip).
2. Unpack it into any folder on any drive, for example `D:\GeoSearch`. The path must have English letters only: Java does not start from a folder such as `Tải về`.
3. Open the new folder `geosearch-{{version}}-windows-x64` in it and double-click `geosearch.cmd`, which Windows can show as `geosearch`. A window with messages opens.
   - If Windows warns about an unknown program, choose **More info**, then **Run anyway**.
   - If the firewall asks about Java, choose **Allow** when phones or other computers shall open the page. **Cancel** blocks them.
4. Open <http://localhost:8080> and [load places](#after-the-first-start).

### Use it on Windows

The server runs as long as its window is open. To run it without a window, see [Start automatically with Windows](#start-automatically-with-windows). All paths in this table start in the folder of GeoSearch:

<!-- cols: 24 76 -->

| To | Do this |
|---|---|
| Stop it | Press Ctrl+C in its window, or close the window |
| Stop it without a window | Run `.\geosearch.cmd stop` in the folder of GeoSearch |
| Start it again | Double-click `geosearch.cmd`. Your places are still there |
| Change settings | Copy `.env.example`, name the copy `.env` and open it with Notepad. Change it, then stop and start GeoSearch. See [Settings](configuration-reference.md) |
| Run a command | Open the folder in Explorer, type `powershell` into the address bar and press Enter. Then run for example `.\geosearch.cmd check`. See [Commands](command-line-reference.md) |
| Read the messages later | Open `logs\geosearch.log` |
| Update it | Stop it and unpack the new version into a new folder. Copy `.env`, `import` and `data` into it, and `config` when you changed the short forms |
| Remove it | Stop it and delete the folder. GeoSearch writes nothing outside of it |

### Start automatically with Windows

**This is optional.** Normally somebody has to double-click `geosearch.cmd` after each restart of the computer, and must not close the window. On a server, or a computer that other people depend on, let Windows do it: GeoSearch then starts together with Windows, runs without a window, and also when nobody is signed in.

The Windows download has the folder `service` for this, beside `geosearch.cmd`:

```text title="geosearch-{{version}}-windows-x64"
geosearch.cmd        starts GeoSearch by hand, in a window
service\
    install.cmd      turns the automatic start on
    uninstall.cmd    turns it off again
    service.ps1      is used by both, not by you
```

1. Move the folder of GeoSearch to where it can stay, on any drive.
2. Double-click `service\install.cmd`, and choose **Yes** when Windows asks for permission.
3. Wait until the window says `It is ready`, then close it. GeoSearch goes on running.

Windows now has a task named `GeoSearch` in the Task Scheduler. It runs with few rights, under the account **Local Service**. To protect it, only administrators can change the program from now on, and other users cannot open the folder. You can still change `.env`, `import`, `config` and `data`.

<!-- cols: 24 76 -->

| To | Do this |
|---|---|
| Restart it, for example after a change of `.env` | Double-click `service\install.cmd` again |
| Stop it until the next start of Windows | Run `Stop-ScheduledTask GeoSearch` in PowerShell as administrator |
| Stop it and undo the start with Windows | Double-click `service\uninstall.cmd`. Do this before you move, update or delete the folder |

<!-- pagebreak -->

## Linux

For systems with glibc, such as Ubuntu, Debian, Fedora and Red Hat. On others, such as Alpine, use the [Docker image](#docker-image) or the [JAR file](#jar-file).

### Install on Linux

1. Download [linux-x64]({{repository}}/releases/download/v{{version}}/geosearch-{{version}}-linux-x64.tar.gz) for Intel and AMD processors, or [linux-arm64]({{repository}}/releases/download/v{{version}}/geosearch-{{version}}-linux-arm64.tar.gz) for ARM.
2. Unpack it into any folder in which you may write, and start it:

   ```bash title="Unpack and start"
   tar -xzf geosearch-{{version}}-linux-x64.tar.gz
   cd geosearch-{{version}}-linux-x64
   ./geosearch.sh
   ```

3. Open <http://localhost:8080> and [load places](#after-the-first-start).

### Use it on Linux

The server runs as long as its terminal is open. To run it without one, see [Start automatically with Linux](#start-automatically-with-linux). All paths in this table start in the folder of GeoSearch:

<!-- cols: 24 76 -->

| To | Do this |
|---|---|
| Stop it | Press Ctrl+C in its terminal, or run `./geosearch.sh stop` in another one |
| Start it again | Run `./geosearch.sh`. Your places are still there |
| Change settings | Copy `.env.example` to `.env`, change it, then stop and start GeoSearch. See [Settings](configuration-reference.md) |
| Run a command | For example `./geosearch.sh check`. See [Commands](command-line-reference.md) |
| Read the messages later | Open `logs/geosearch.log` |
| Update it | Stop it and unpack the new version into a new folder. Copy `.env`, `import` and `data` into it, and `config` when you changed the short forms |
| Remove it | Stop it and delete the folder. GeoSearch writes nothing outside of it |

### Start automatically with Linux

**This is optional**, and meant for a server. GeoSearch then starts together with the machine, as a service of systemd, and needs no open terminal. The script for this is in the folder `service` of the Linux download. Put the folder of GeoSearch where it can stay, and run this in it:

```bash title="In the folder of GeoSearch"
sudo ./service/install.sh
```

The service runs under your user. The command says when it is ready, or what is wrong with the settings. A port below 1024, such as 80, works too. On Fedora and Red Hat, first move the folder below `/opt`: their protection does not let services start from a home folder.

If you work as root, or want a user only for GeoSearch, create one and give it the folder:

```bash title="A user only for GeoSearch, in the folder of GeoSearch"
sudo useradd --system --shell /usr/sbin/nologin geosearch
sudo chown -R geosearch: .
sudo ./service/install.sh --user geosearch
```

This user must be able to reach the folder, for example below `/opt`. Commands then start with `sudo -u geosearch`, such as `sudo -u geosearch ./geosearch.sh check`.

<!-- cols: 24 76 -->

| To | Do this |
|---|---|
| Stop, start or restart it | `sudo systemctl stop geosearch`, `start` or `restart` |
| See if it runs, read the messages | `systemctl status geosearch`, `journalctl -u geosearch` |
| Undo it | `sudo ./service/uninstall.sh`. Do this before you move, update or delete the folder |

<!-- pagebreak -->

## macOS

For macOS 13 or newer.

### Install on macOS

1. Download [macos-arm64]({{repository}}/releases/download/v{{version}}/geosearch-{{version}}-macos-arm64.tar.gz) for Apple silicon (M1 and later), or [macos-x64]({{repository}}/releases/download/v{{version}}/geosearch-{{version}}-macos-x64.tar.gz) for Intel.
2. Unpack it into any folder and start it in the Terminal:

   ```bash title="Unpack and start"
   tar -xzf geosearch-{{version}}-macos-arm64.tar.gz
   cd geosearch-{{version}}-macos-arm64
   ./geosearch.sh
   ```

3. macOS blocks the first start, because Apple has not checked this program. Open **System Settings > Privacy & Security**, press **Open Anyway** and start it again. Apple [explains the steps](https://support.apple.com/en-us/102445).
4. Open <http://localhost:8080> and [load places](#after-the-first-start).

### Use it on macOS

The server runs as long as its window of the Terminal is open. To run it without one, see [Start automatically with a Mac](#start-automatically-with-a-mac). All paths in this table start in the folder of GeoSearch:

<!-- cols: 24 76 -->

| To | Do this |
|---|---|
| Stop it | Press Ctrl+C in its window, or run `./geosearch.sh stop` in another one |
| Start it again | Run `./geosearch.sh`. Your places are still there |
| Change settings | Copy `.env.example` to `.env`, change it, then stop and start GeoSearch. The Finder hides both files until you press Cmd+Shift+. in the folder. See [Settings](configuration-reference.md) |
| Run a command | For example `./geosearch.sh check`. See [Commands](command-line-reference.md) |
| Read the messages later | Open `logs/geosearch.log` |
| Update it | Stop it and unpack the new version into a new folder. Copy `.env`, `import` and `data` into it, and `config` when you changed the short forms |
| Remove it | Stop it and delete the folder. GeoSearch writes nothing outside of it |

### Start automatically with a Mac

**This is optional**, and meant for a Mac that other people depend on. GeoSearch then starts together with it, also when nobody is signed in. The script for this is in the folder `service` of the macOS download.

1. Put the folder of GeoSearch where it can stay, but not into Desktop, Documents or Downloads, which macOS closes for services.
2. Start GeoSearch there once by hand, so that macOS allows it, and stop it again.
3. Run this in the folder:

```bash title="In the folder of GeoSearch"
sudo ./service/install.sh
```

The service runs under your user. The messages are in `logs/geosearch.log`.

<!-- cols: 24 76 -->

| To | Do this |
|---|---|
| Restart it, for example after a change of `.env` | `sudo launchctl kickstart -k system/geosearch` |
| Stop it, and undo the start with the Mac | `sudo ./service/uninstall.sh`. Do this before you move, update or delete the folder. After `./geosearch.sh stop`, macOS starts it again |

<!-- pagebreak -->

## Docker image

For x86 and ARM. You do not need the source code. The image is `{{image}}`, and its tag `server` is the server without the demo page.

1. Create a folder with the two empty folders `import` and `config`, and put [docker-compose.yml]({{repository}}/releases/download/v{{version}}/docker-compose.yml) of the release beside them. Otherwise Docker on Linux creates both for root, and you cannot put files into them.
2. Start it in this folder:

   ```bash title="In the folder of docker-compose.yml"
   docker compose up -d
   ```

3. Open <http://localhost:8080> and [load places](#after-the-first-start).

The container runs in the background and starts again with the machine, until you stop it. Run all commands in the folder of `docker-compose.yml`:

<!-- cols: 24 76 -->

| To | Do this |
|---|---|
| Stop it, start it again | `docker compose stop`, `docker compose start`. Docker Desktop has buttons for both. Your places are still there |
| Change settings | Write them into a file `.env` beside `docker-compose.yml`, then run `docker compose up -d`. For another port or address, first run `docker compose down`. See [Settings](configuration-reference.md) |
| Load files from a folder | Put them into the folder `import` beside `docker-compose.yml`, then run `docker compose restart app` |
| Change the short forms | Put [synonyms.txt]({{repository}}/releases/download/v{{version}}/synonyms.txt) into the folder `config` beside it, change it, then run `docker compose restart app` |
| Run a command | For example `docker compose exec app geosearch check`. See [Commands](command-line-reference.md) |
| Read the messages | `docker compose logs -f app`. Ctrl+C ends the reading, not the server |
| Stay with one version | Write `GEOSEARCH_VERSION={{version}}` into `.env`. Do this on a server that others depend on, otherwise it takes the latest |
| Update it | Replace `docker-compose.yml` by that of the [new release]({{repository}}/releases/latest), and set the new `GEOSEARCH_VERSION` when `.env` has one. Then run `docker compose pull` and `docker compose up -d` |
| Remove it, keep the places | `docker compose down` |
| Remove everything | `docker compose down -v --rmi all`. **This also deletes the saved places** |

<!-- pagebreak -->

## JAR file

For any system with Java 21 or newer. `java -version` shows which one you have.

1. Create a folder for GeoSearch. It keeps its files, such as `.env`, `import`, `config` and `data`, in the folder in which you start it. On Windows, the path must have English letters only.
2. Put [geosearch-{{version}}.jar]({{repository}}/releases/download/v{{version}}/geosearch-{{version}}.jar) into it, or [geosearch-server-{{version}}.jar]({{repository}}/releases/download/v{{version}}/geosearch-server-{{version}}.jar) for the server without the demo page.
3. Start it in a terminal in this folder. On Windows, open the folder in Explorer, type `powershell` into the address bar and press Enter:

   ```bash title="In the folder of the JAR file"
   java -jar geosearch-{{version}}.jar
   ```

4. Open <http://localhost:8080> and [load places](#after-the-first-start).

> [!NOTE]
> A double click on the JAR file starts the server too, but **nothing appears on the screen**: it runs in the background. Stop it with the command `stop` below.

<!-- cols: 24 76 -->

| To | Do this |
|---|---|
| Stop it | Press Ctrl+C in its terminal |
| Stop it after a double click, or when its terminal is closed | Open a terminal in this folder, as in step 3, and run `java -jar geosearch-{{version}}.jar stop` |
| Change settings | Write them into a file `.env` in this folder, then stop and start GeoSearch. In Notepad, save it with the type **All files**, otherwise it becomes `.env.txt`. See [Settings](configuration-reference.md) |
| Load files | Put them into a folder `import` here and start GeoSearch again |
| Change short forms | Put [synonyms.txt]({{repository}}/releases/download/v{{version}}/synonyms.txt) into a folder `config` here, change it and start GeoSearch again |
| Run a command | For example `java -jar geosearch-{{version}}.jar check`. See [Commands](command-line-reference.md) |
| Use more memory | Start it with `java -XX:MaxRAMPercentage=75 -jar …`. Java alone takes a quarter |
| Read the messages later | Open `logs/geosearch.log` |
| Update it | Stop it and replace the JAR file by the new one |
| Remove it | Stop it and delete the folder |
| Start it with the machine | Use the download for your system or Docker instead |

<!-- pagebreak -->

## Source code

```bash title="Get the source code"
git clone {{repository}}.git
cd GeoSearch
```

Run all of it, or only the part that you need. The settings of the server are always in `backend/.env`, and your data files in `backend/import`.

<!-- cols: 30 34 36 -->

| Way | You need | You get |
|---|---|---|
| [With Docker](#build-it-with-docker) | Docker with Compose 2.24 or newer | Page and API on <http://localhost:8080> |
| [With the start script](#start-script) | A JDK 21 and Node.js 22.12, or newer | Page and API on <http://localhost:8080> |
| [The server alone](#server-alone), folder `backend` | A JDK 21 or newer | API on <http://localhost:8080> |
| [The page alone](#page-alone), folder `frontend` | Node.js 22.12 or newer, and a running server | Page on <http://localhost:5173> |

### Build it with Docker

Run all commands in the folder `docker`:

```bash title="Build and start"
cd docker
docker compose up -d --build
```

<!-- cols: 24 76 -->

| To | Do this |
|---|---|
| Stop it, start it again | `docker compose stop`, `docker compose start` |
| Change settings | Those of the server are in `backend/.env`, the port and PostgreSQL in [`docker/.env`](configuration-reference.md#docker-compose). Then run `docker compose up -d`. For another port or address, first run `docker compose down` |
| Update it | `git pull`, then `docker compose up -d --build`. Commit changes of your own before, such as those of `synonyms.txt` |
| Remove everything | `docker compose down -v --rmi all`. **This also deletes the saved places** |

> [!IMPORTANT]
> Up to 0.3.0, Docker read the `.env` of the main folder. Before you update from there, move it to `backend/.env`, or copy its missing lines when that file exists already. Write its port, address and PostgreSQL as [`HOST_PORT`, `HOST_ADDRESS`, `COMPOSE_PROFILES` and `POSTGRES_PASSWORD`](configuration-reference.md#docker-compose) into `docker/.env`. Without this, the server starts **without your admin key**.

### Start script

It builds the page and the server, and starts them. The first start downloads the libraries and takes a few minutes. When you see `Ready`, open <http://localhost:8080>.

```powershell title="Windows, in PowerShell"
powershell -ExecutionPolicy Bypass -File start.ps1
```

```bash title="Linux, macOS"
./start.sh
```

<!-- cols: 30 70 -->

| To | Do this |
|---|---|
| Stop it | Press Ctrl+C. If the server still runs after its window was closed, run `.\geosearch.cmd stop` or `./geosearch.sh stop` in the main folder |
| Start the server without the page and Node.js | Add `-BackendOnly`, on Linux and macOS `--backend-only` |
| Use another port | Add `-BackendPort 8081`, or `--backend-port 8081` |
| Try it with a PostgreSQL and sample places | Add `-Database`, or `--database`. This needs Docker |
| Stop this PostgreSQL | It runs on after Ctrl+C. Run `docker compose -p geosearch-dev --profile db down`, with `-v` at the end to delete its data too |
| Update it | Run `git pull` and start it again |

### Server alone

The folder `backend` is a complete server, which you can copy out of the project. It needs no Node.js:

```bash title="Build and start in the folder backend"
cd backend
sh ./mvnw -q package -Dmaven.test.skip=true
# Windows: .\mvnw.cmd -q package "-Dmaven.test.skip=true"
java -jar target/geosearch.jar
```

Ctrl+C stops it, or `java -jar target/geosearch.jar stop` in the same folder. To change the program itself, read the chapter [Architecture](architecture.md).

### Page alone

The folder `frontend` is the web page, made with React and Vite. It has no data of its own: it shows what a GeoSearch server answers, so one must be running. Any of the ways above is fine, also on another machine. Use this way to change the page, or to put it on a web server of your own.

```bash title="Start the page in the folder frontend"
cd frontend
npm ci
npm run dev
```

Open <http://localhost:5173>. A change of the code appears in the browser at once.

<!-- cols: 34 66 -->

| To | Do this |
|---|---|
| Stop it | Press Ctrl+C in its terminal. The server goes on running |
| Use a server on another address | Copy `.env.example` to `.env.local`, write for example `GEOSEARCH_BACKEND_URL=http://192.168.1.20:8080` into it, and start the page again |
| Use another port for the page | `npm run dev -- --port 5174` |
| Test it | `npm test`, and `npm run typecheck` for the types |
| Build it for a web server | `npm run build`. The files are then in `dist`. [Your own web page](deployment-guide.md#your-own-web-page) shows how to publish them |

If you do not want to change it, you need no source code: every download shows the page on port 8080, and a release has it ready as `geosearch-web-{{version}}.zip`.

## After the first start

The log names the addresses, and where the settings come from:

<!-- cols: 56 44 -->

| Open | You see |
|---|---|
| <http://localhost:8080> | The demo page. The server alone answers with 404 |
| <http://localhost:8080/scalar> | The API reference, to try requests |
| <http://localhost:8080/actuator/health/readiness> | `{"status":"UP"}`: the data was read and searches work |

Then go on with these steps:

1. **Load places.** Press **Nạp file** on the page. To try it, choose [places-basic.xlsx]({{repository}}/raw/main/backend/import/samples/places-basic.xlsx) with 100 made-up places, which is also in the folder `import/samples` of a download. For your own file, see [Your data](data-guide.md).
2. **Add the results of VietMap** with a [key](#vietmap-key).
3. **Set an admin key** before other people can reach the server, and work through [Going live](deployment-guide.md#going-live). Without a key, everyone who can reach the server can change your data.

When something is wrong, run the command [`check`](command-line-reference.md#check). It says what to repair.

## VietMap key

With a key of your own, the results of VietMap are in the same list as your places. VietMap gives a free quota. The [price list]({{pricing}}) has the current numbers.

1. Fill in the form on <{{register}}>. A private person writes "Individual" as the company.
2. Open the link in the e-mail within 24 hours. If there is no e-mail, look into the spam folder.
3. A second e-mail brings two keys. Take the one named **Services**. The other one, **Tilemap**, is only for showing maps, and VietMap refuses searches with it.
4. Write it into `.env`, at [the place for your way](configuration-reference.md#how-settings-work), and start GeoSearch again:

   ```ini title=".env"
   VIETMAP_API_KEY=your-services-key
   ```

5. Run the command `check --vietmap`. It sends one search to VietMap and must print `The key works`.

Keep the key on the server, never in a page or an app. More about the sign-up is in the [documentation of VietMap](https://maps.vietmap.vn/docs/map-api/console/register-api-key/).

## Stop a server that you cannot find

GeoSearch still answers on <http://localhost:8080>, or a new start says that port 8080 is in use, but you see no window. Go through this list:

<!-- cols: 34 66 -->

| It was started | Stop it |
|---|---|
| By a double click, or in a window that is closed | Run `stop` in its folder: `.\geosearch.cmd stop`, `./geosearch.sh stop` or `java -jar geosearch-{{version}}.jar stop`. For another port, add `--port 9090` |
| With Docker | `docker ps` lists what runs. Then run `docker stop geosearch-app-1` with the name from the list |
| With the machine | As described in [Windows](#start-automatically-with-windows), [Linux](#start-automatically-with-linux) or [macOS](#start-automatically-with-a-mac) |

If you do not know how it was started, ask the system which program has the port:

```powershell title="Windows, in PowerShell"
Get-Process -Id (Get-NetTCPConnection -State Listen -LocalPort 8080).OwningProcess
```

```bash title="Linux"
sudo ss -ltnp 'sport = :8080'
```

```bash title="macOS"
sudo lsof -nP -iTCP:8080 -sTCP:LISTEN
```

The answer has the name of the program, and its number under `Id`, `pid` or `PID`. If it is `java` or `javaw`, end it with `Stop-Process -Id` or `kill` and this number. If it is `wslrelay` or has `docker` in its name, GeoSearch runs in a container: use `docker stop`.

## Where the files are

![Where the files are in each way to run](images/files.svg)

The JAR file has the files of a download, in the folder in which you start it. You create `.env`, `import` and `config` yourself.

## Rename and move files

<!-- cols: 44 56 -->

| You | What happens |
|---|---|
| Rename or move the whole folder of GeoSearch | Everything works as before. If it starts with the machine, undo this first and set it up again at the new place. With Docker, the saved places stay in their volume |
| Copy only the folder `backend` | It is a complete server. `docker`, `frontend` and the start scripts need the whole project |
| Give `.env` another name or place | It is not read, and the defaults count. The log after the start and `check` name a file such as `.env.txt`, which some editors make of it. With Docker they cannot see it |
| Start the JAR file in another folder | `.env`, `import`, `config` and `data` are looked for there. The scripts `geosearch.cmd` and `geosearch.sh` can be called from anywhere. In an IDE, set the working directory to `backend` |
| Rename a file in `import` | Nothing changes after `sync`: places are known by their `Id`, not by the file |
| Take a file out of `import`, or put it into a subfolder | Its places are gone after `sync` |
| Rename or delete `config/synonyms.txt` | The built-in short forms count, and the log and `check` say so. `GEOSEARCH_SYNONYMS_FILE` names another file, which then must exist. In the source code, keep the file when you build: the built-in ones are taken from it |
| Delete or move `data` | The places that were added on the page or through the API are gone. Put the folder back and restart |

## Other files of a release

All files are on [{{repository}}/releases]({{repository}}/releases).

<!-- cols: 46 54 -->

| File | Content |
|---|---|
| `geosearch-web-{{version}}.zip` | The demo page as static files, for [a web server of your own](deployment-guide.md#your-own-web-page) |
| `openapi.json`, `geosearch.postman_collection.json` | The API, for tools and for Postman |
| `SHA256SUMS` | Checksums. Compare them with `Get-FileHash <file>` in PowerShell, `sha256sum <file>` on Linux or `shasum -a 256 <file>` on macOS |
