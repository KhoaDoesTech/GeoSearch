# Commands

The program that runs the server also has commands. Every way to run GeoSearch includes them.

![Which commands need a running server](images/commands.svg)

| Command | Purpose |
|---|---|
| [`check`](#check) | Check settings, synonyms, port, data and folders, and say what to repair |
| [`validate`](#validate) | Show what the server can use of a data file |
| [`import`](#import) | Add, update or replace places from files |
| [`delete`](#delete) | Delete places by their ids, or all places |
| [`sync`](#sync) | Read the import folder and the database again |
| [`status`](#status) | Show what the server holds and how it is set up |
| [`search`](#search) | Try a search |
| [`stop`](#stop) | Stop the server, also one that runs without a window |
| `version`, `help` | Show the version, list the commands. `help import` explains one of them |

Without a command, the program starts the server.

## Call a command

<!-- cols: 36 64 -->

| Way to run | Call |
|---|---|
| Windows, download or source code | `.\geosearch.cmd check` |
| Linux and macOS, download or source code | `./geosearch.sh check` |
| Docker, the server is running | `docker compose exec app geosearch check`, in the folder of `docker-compose.yml` |
| Docker, the server is stopped | `docker compose run --rm app check` |
| JAR file | `java -jar geosearch-{{version}}.jar check` |

`geosearch` alone is not a command of your system. Call the script in the main folder of GeoSearch, in PowerShell with `.\` in front. In the source code, run `start.ps1` or `start.sh` once before, because they build the program.

The examples use `./geosearch.sh`. A line with `$` is what you type, without the `$`. The lines below it are the answer. The scripts work from any folder: they take the settings beside the script, in the source code those of `backend`, and the files that you name from the folder where you are. The JAR file reads `.env` in the current folder.

A container does not see the files of your machine. Send a file through the standard input, which is written as `-`:

```bash title="Send a file into the container"
docker compose exec -T app geosearch import - < places.csv
```

PowerShell has no `<`. There, run it with `cmd /c 'docker compose … < places.csv'`.

### Options for a server

`import`, `delete`, `sync`, `status` and `search` have these options:

| Option | Meaning |
|---|---|
| `--url` | Address of the server, such as `https://geosearch.example.com`. Otherwise the server on this machine with the port of your settings |
| `--json` | Print the answer of the server unchanged, for programs. The fields are in the chapter [API reference](api-reference.md#your-places) |

`import`, `delete` and `sync` send the admin key in `GEOSEARCH_ADMIN_KEY`, from the system or from `.env`. For a server on another machine, set the variable to its key and use `https://`.

### Exit codes

| Code | Meaning |
|---|---|
| 0 | Done. Warnings of `check` and rows skipped by `import` also count as done |
| 1 | Failed, or problems were found |
| 2 | Wrong usage, for example an unknown option. Nothing was done |

## Each command

### check

Run it before the first start, after a change of the settings, and when something does not work. It changes nothing and never shows keys or passwords.

```console title="One setting is wrong and one is misspelled"
$ ./geosearch.sh check
OK       Settings   4 settings in /opt/geosearch/.env
WARNING  Settings   GEOSEARCH_PROT is no setting of GeoSearch and has no effect
                    Did you mean GEOSEARCH_PORT?
PROBLEM  Settings   GEOSEARCH_WEB_ENABLED: must be true or false
                    The server does not start with it
OK       Synonyms   /opt/geosearch/config/synonyms.txt
OK       Port       8080 is free
OK       Access     Changes need the admin key
WARNING  VietMap    No key: only your own places are searched
                    Set VIETMAP_API_KEY to add the results of VietMap
OK       Import     places.xlsx, rows: 100
OK       Storage    No saved places in /opt/geosearch/data
OK       Memory     Enough for the data, rows: 100

Problems: 1, warnings: 2
```

With a **warning** the server starts, but may not do what you want. With a **problem** it does not start, or a part of it does not work.

`--vietmap` also sends one search to VietMap to try the [key](installation-guide.md#vietmap-key). It counts for the quota.

### validate

Reads files exactly as the server would. Nothing is sent or changed.

```console title="Two rows cannot be used"
$ ./geosearch.sh validate places.csv
places.csv: 4 of 6 rows can be used, with 3 different ids
  Columns read:  Id (id), Name (name), Address (address), Point (point)
  Columns kept:  Phone
  Row 5: Id is empty
  Row 7: Point is not "lat,lng" with a latitude from -90 to 90 and a longitude from -180 to 180
```

- **Columns read** are used by the search, **columns kept** are only returned. See the accepted [names of columns](data-guide.md#columns) and the [messages](data-guide.md#when-data-is-refused).
- Several files and patterns such as `exports/*.csv` are possible. Ids that are in more than one file are reported.
- The first 20 rows with a problem are listed, all of them with `--all`.

### import

Sends files to the server:

```console title="Two files, one with a row that is skipped"
$ ./geosearch.sh import new-shops.csv exports/*.json
new-shops.csv: added 4, replaced 0, removed 0, skipped 1
  Row 5: Id is empty
exports/shops.json: added 100, replaced 0, removed 0, skipped 0
Rows that are searched now: 204
```

Places with a new id are added, those with a known id are replaced, and all others stay.

| Option | Meaning |
|---|---|
| `--replace` | Make the places equal to this one file, and remove those that are not in it. Places of the import folder stay |
| `--delete-missing` | With `--replace` and a database: agree that its other rows are deleted. Without it, the server refuses and says how many |

- When one of several files is refused, the others are still sent, and the exit code is 1.
- `--replace` takes only one file, because each would remove the places of the one before. Put several files into the import folder and use `sync`.

### delete

```bash title="Delete two places, or all of them"
./geosearch.sh delete HM-00001 "Store 7/A"
./geosearch.sh delete --all --yes
```

Deletes the places with all their names, also in the database.

- Unknown ids are ignored. When there is no place with any of the ids, the exit code is 1.
- An id that starts with `-` comes after `--`, as in `delete -- -15`.
- `--all` deletes every place except those of the import folder, and only works together with `--yes`.
- To delete places of the import folder, change or take away the file and run `sync`.

> [!WARNING]
> A deletion cannot be undone. With ids, the command does not ask first.

### sync

Reads the import folder and the database again. Use it after files or rows were changed there. When something cannot be read, the server keeps what it had, and the exit code is 1.

### status

Shows what the server holds:

```console title="A server without VietMap"
$ ./geosearch.sh status
Server         GeoSearch {{version}} at http://localhost:8080
Rows           100
Last change    2026-12-22 19:14:54 +07:00
Changes go to  the server
Import files   places.xlsx
Last read      2026-12-22 19:14:54 +07:00
Skipped rows   0
VietMap        off, no key
Admin key      needed for changes
Largest file   4 GB
```

The exit code is 1 when the server does not answer, is still loading, or could not read its data.

### search

Tries a search:

```console title="The first two places for “phong kham”"
$ ./geosearch.sh search phong kham --limit 2 --sources dataset
#  Id        Name                                           Address
1  HM-00015  Phòng Khám Phương Nam 413 Cách Mạng Tháng Tám  413 Cách Mạng Tháng Tám, Xã ...
2  HM-00020  Phòng Khám Kim Liên 111 Phan Đình Phùng        111 Phan Đình Phùng, Xã Nghĩa Thành, ...
```

| Option | Meaning |
|---|---|
| `--limit` | Most results to show, 10 by default |
| `--focus` | Position of the user as `lat,lng`. Nearer places rank higher |
| `--sources` | `dataset` for your places, `vietmap`, or both. Searches with VietMap count for its quota |

### stop

Stops the server that was started in the same folder: by a double click, in another window, or by a window that is closed.

```console title="Windows, in the folder of GeoSearch"
> .\geosearch.cmd stop
GeoSearch on port 8080 was stopped
```

- It also finds the server after the port in the settings was changed. When several run in this folder, choose one with `--port 9090`.
- When no server was stopped, the exit code is 1. Then see [Stop a server that you cannot find](installation-guide.md#stop-a-server-that-you-cannot-find).
- The saved places stay. A change that is still being sent is not made.
- A container and a service have their own commands, such as `docker compose stop`.

## Scheduled jobs

These jobs load an export every night at 02:00. `validate` stops them when a row is wrong. Leave it out when such rows may be skipped. The commands never ask a question, and the scheduler sees the exit code.

Put the script into the folder of GeoSearch, wherever that is, and write the path of your export into it.

### Windows

```bat title="nightly-import.cmd, in the folder of GeoSearch"
@echo off
cd /d "%~dp0"
call geosearch.cmd validate D:\exports\places.csv >> logs\import.log 2>&1 || exit /b 1
call geosearch.cmd import D:\exports\places.csv >> logs\import.log 2>&1 || exit /b 1
```

Then create the job in PowerShell as administrator, in the same folder:

```powershell title="Every night at 02:00"
$action = New-ScheduledTaskAction -Execute "$PWD\nightly-import.cmd"
$trigger = New-ScheduledTaskTrigger -Daily -At 02:00
Register-ScheduledTask -TaskName 'GeoSearch import' -Action $action -Trigger $trigger `
    -User 'NT AUTHORITY\LOCAL SERVICE'
```

The job runs with few rights, under the account **Local Service**. It must be able to read the folder of GeoSearch and the export, and to write into `logs`. After [Start automatically with Windows](installation-guide.md#start-automatically-with-windows) it can do so in the folder of GeoSearch. Try the job once with `Start-ScheduledTask 'GeoSearch import'` and look into `logs\import.log`.

### Linux and macOS

```bash title="nightly-import.sh, in the folder of GeoSearch"
#!/bin/sh
set -e
cd "$(dirname "$0")"
./geosearch.sh validate /srv/exports/places.csv
./geosearch.sh import /srv/exports/places.csv
```

Run `chmod +x nightly-import.sh`, then `crontab -e` as a user who may read `.env`, and add this line with your path:

```bash title="Every night at 02:00"
0 2 * * * /home/anna/geosearch/nightly-import.sh >> /home/anna/geosearch/logs/import.log 2>&1
```

### Docker

Put the script beside `docker-compose.yml`. `-T` is needed because a job has no terminal:

```bash title="nightly-import.sh, beside docker-compose.yml"
#!/bin/sh
set -e
cd "$(dirname "$0")"
docker compose exec -T app geosearch validate - < /srv/exports/places.csv
docker compose exec -T app geosearch import - < /srv/exports/places.csv
```

Run `chmod +x nightly-import.sh`, then `crontab -e` as a user who may run `docker`, and add this line with your path:

```bash title="Every night at 02:00"
0 2 * * * /home/anna/geosearch/nightly-import.sh >> /home/anna/geosearch/import.log 2>&1
```

## Messages

<!-- cols: 44 56 -->

| Message | What to do |
|---|---|
| `No server answers at …` | Start the server, or give its address with `--url` |
| `… does not answer like GeoSearch` | Another program or a proxy answers. Check the address and the port |
| `The server does not accept the admin key` | Set `GEOSEARCH_ADMIN_KEY` to the key of that server. After a change of the key, restart the server |
| `No secure connection to …` | The certificate has expired, belongs to another host name, or its authority is not known to Java |
| `The file has 3 GB, the server takes 2 GB` | The limit is the [memory of the server](installation-guide.md#requirements). Give it more, or leave out columns that nobody needs |
| `The proxy in front of … does not take files of this size` | Raise the limit of the [proxy](deployment-guide.md#https-with-a-reverse-proxy) |
| Vietnamese letters are wrong in PowerShell variables or files | Run `[Console]::OutputEncoding = [Text.Encoding]::UTF8` first |
| `java -jar` on Windows does not find names with Vietnamese letters | Use `geosearch.cmd` |
