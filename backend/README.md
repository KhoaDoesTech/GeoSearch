# GeoSearch server

GeoSearch searches your own places and VietMap at the same time and returns one list. It also works with only one of the
two. This is its API, without the web page. This folder works on its own: copy it, or clone the whole project, and use
only this part. It needs a **JDK, version 21 or newer**, and neither Node.js nor a database. The first build downloads its
libraries from the internet. To run it with Docker instead, see chapter 4 of the [documentation](https://github.com/KhoaDoesTech/GeoSearch/blob/main/docs/GeoSearch-Documentation.pdf).

On Windows, choose a folder whose path has English letters only.

## Start it

Run these commands in this folder:

```powershell
# Windows, in PowerShell
Copy-Item .env.example .env
.\mvnw.cmd -q package "-Dmaven.test.skip=true"
java -jar target\geosearch.jar
```

```bash
# Linux, macOS
cp .env.example .env
sh ./mvnw -q package -Dmaven.test.skip=true
java -jar target/geosearch.jar
```

It is ready when <http://localhost:8080/actuator/health/readiness> answers `UP`. The description of the API, where you can
also try it, is on <http://localhost:8080/scalar>. `Ctrl+C` stops the server.

Stop the server before you build it again. When the build does not start on Windows and the name of your user has letters
such as `Đ`, run this first: `$env:MAVEN_USER_HOME = "$PWD\target\maven"`.

## Settings

They are in `.env` in this folder. All are optional, and [`.env.example`](.env.example) lists them with their defaults.
Write the key of VietMap behind `VIETMAP_API_KEY=` for the hybrid search. Without it, the server searches your own places.
Start the server again after a change.

Set `GEOSEARCH_ADMIN_KEY` before other machines can reach the server, and `GEOSEARCH_ALLOWED_ORIGINS` when web pages of
another address call it.

## Load places

Choose one way:

| Way | How |
| --- | --- |
| Files | Put `.xlsx`, `.csv` or `.json` files into `import/`. The server reads them when it starts |
| API | Send a file, as below |
| PostgreSQL | Set `GEOSEARCH_DATABASE_URL` |

`import/samples` has files to try. In PowerShell, write `curl.exe` instead of `curl`:

```bash
curl -F "file=@import/samples/places-basic.xlsx" http://localhost:8080/api/v1/dataset/places
curl "http://localhost:8080/api/v1/autocomplete?text=tran+phu&focus=10.7769,106.7009"
```

With an admin key, add `-H "X-API-Key: <key>"` to the first command. Places that you send are kept in `data/`.

## Check and test

```bash
java -jar target/geosearch.jar check     # finds wrong settings and data
sh ./mvnw verify                         # the tests, on Windows: .\mvnw.cmd verify
```

The documentation explains the data (chapter 3), the operation on a server (4), every setting (5) and the API (7 and 8).
