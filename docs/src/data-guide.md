# Your data

## Your table

Prepare your places as a table, in Excel, CSV, JSON or PostgreSQL. The standard table has the columns `Id`, `Name`, `Address` and `Point`. All others are your own.

![A table with two places](images/columns.svg)

> [!WARNING]
> Reading needs no key: everyone who can reach the server can search and read **every** column of a place by its id. Do not load columns that users must not see, such as internal notes or personal data.

### Columns

| Column | Content | Other accepted names |
|---|---|---|
| `Id` | Your own identifier, which never changes, such as a shop number. Not the row number | mã |
| `Name` | The name that users search for | tên |
| `Address` | Optional. Needed to search by address and to filter by area | địa chỉ |
| `Point` | Latitude and longitude in one column: `10.757,106.676` | coordinates, tọa độ |
| `Lat`, `Lng` | The position in two columns, if you have no `Point` | latitude, vĩ độ, lon, long, longitude, kinh độ |
| `CityId`, `DistId`, `WardId` | Optional. VietMap ids of province, district and ward. They count instead of the address | |
| Any other | Optional. Kept, and [returned for one place](api-reference.md#read-a-place), not in the results of a search | |

- In names of columns, capital letters, accents, spaces, `_` and `-` do not matter. `Toạ độ` and `toa_do` are the same.
- Empty rows are ignored and do not count. Spaces around a value are removed, also invisible ones.
- Ids are text: `007` and `7` are two places. In a database, the type of the column decides.
- A place with several names has one row for each name, all with the same `Id`. It is found by each name and returned once. Load all its rows together, because a new upload of an `Id` replaces them.

### Names

Write a name as users search for it, with the brand: `Hoa Mai Trần Phú` instead of `SG001 - CN Trần Phú`. Codes and remarks belong into columns of their own, which are kept with the place.

> [!TIP]
> Fill `Name` and `Address` well. They also tell GeoSearch which results of VietMap are places that you have too. Without the brand or the address, such a place can be shown twice.

### Coordinates

Use WGS 84 in decimal degrees, latitude first. Web maps show them like this.

| Value | Accepted |
|---|---|
| `10.757,106.676` | Yes. With a decimal comma, write `10,757;106,676` |
| `106.676,10.757` | Yes, longitude first. A latitude is never above 90, so it is read and returned as `10.757,106.676` |
| `(10.757, 106.676)`, `[106.676; 10.757]` | Yes, spaces and brackets do not matter |
| `10°45'25"N` | No, convert it to decimal degrees first |

### Addresses

Write the address from the smallest part to the largest, separated by commas, and always with the province. [Short forms](#short-forms-and-synonyms) such as `P.4`, `Q5` and `TP.HCM` are understood.

Units from before and after the merger of July 2025 are both accepted, also mixed. Users find the place by both:

- 197 Trần Phú, Phường 4, Quận 5, TP.HCM
- 197 Trần Phú, Phường Chợ Quán, Thành phố Hồ Chí Minh

When the address could mean two areas, such as `Phường 5` without its province, the place is still found by its name and street, but not by its area.

Without any address, a place is found by its name. A search for a part of the name with a city, such as `cây bàng hà nội`, can then show other places in that city first.

## File formats

| Format | Rules |
|---|---|
| Excel | `.xlsx` without a password, not `.xls`. The first sheet that is not hidden is read, its first row holds the names of the columns. Formulas count with their last result, and errors such as `#N/A` are empty |
| CSV | UTF-8, in Excel **CSV UTF-8**. Separated by comma, semicolon or tab. Values that contain the separator are in double quotes, a double quote inside them is written twice |
| JSON | UTF-8, a list of objects as below. Values are text, numbers, `true`, `false` or `null`, not lists or objects |

> [!TIP]
> In Excel, format columns with ids and phone numbers as **Text** before you type into them. Otherwise Excel removes leading zeros.

```text title="places.csv"
Id,Name,Address,Point,Phone
HM-00001,Nhà Thuốc Hoa Mai,"197 Trần Phú, Phường 4, Quận 5, TP.HCM","10.757,106.676",028 0000 1234
```

```json title="places.json"
[{ "Id": "HM-00001", "Name": "Nhà Thuốc Hoa Mai", "Point": "10.757,106.676" }]
```

### Samples

They are in the folder `import/samples` of a download and in [backend/import/samples]({{repository}}/tree/main/backend/import/samples) of the source code. All places in them are made up. The server does not load them by itself: choose one on the page, or run [`import`](command-line-reference.md#import).

| File | Use it to |
|---|---|
| `places-basic.xlsx` | Start: 100 places with the four standard columns. Copy it and replace the rows by your own |
| `places-10000.xlsx`, `places-10000.csv` | Try a large file with `Lat`, `Lng` and more columns: phone, category, opening hours |
| `places-with-errors.csv` | See how rows that cannot be used are reported: 5 of its 9 rows are loaded, one of them with its longitude first, which is corrected |

### Limits

| Limit | Value |
|---|---|
| Number of places | No fixed limit. All must fit into the [memory of the server](installation-guide.md#requirements). If they do not, the change is refused and the old places stay |
| Size of a file | No fixed limit either. A file of 100 MB with 1,000,000 places was loaded on a server with 3 GB of memory. A reverse proxy can have a limit of its own |
| Columns | 16,384, as in Excel |

## Load and update

![Where places come from and where changes are kept](images/data-sources.svg)

| Way | Use it when |
|---|---|
| Web page | A person [maintains the places](user-guide.md#manage-your-data) |
| [Commands](command-line-reference.md) | A scheduled job loads an export: `validate`, then `import` |
| [Import folder](#import-folder) | Another system can write its files to the server. GeoSearch never changes them |
| API | Another system [sends every change](integration-guide.md#keep-your-data-up-to-date) |
| [PostgreSQL](#postgresql) | The places are already in a database, or several servers share them |

The ways can be combined. When the same `Id` comes from several of them, a place in PostgreSQL, or one that was added on the page or through the API, counts instead of the one in the import folder. Inside the folder, the file whose name comes last counts.

### Add or replace

![What happens to the places that are already loaded](images/add-or-replace.svg)

- With a database, **Replace all** deletes rows of your table, so the API and the command `import` ask for a confirmation. The page always asks.
- A place of the import folder can only be deleted in its file.
- Changes in the import folder or directly in the database are not noticed by themselves. Use **Đọc lại dữ liệu** on the page or the command `sync` after them.
- Searches continue while data is loaded.
- An upload that fails or arrives only in part changes nothing. Once the server has the whole file, it finishes in any case. The page also copes with a [lost connection or a closed window](user-guide.md#while-a-file-is-sent).

### Import folder

1. Copy your files into the folder `import`. It is beside `geosearch.cmd`, `geosearch.sh` or `docker-compose.yml`, with the JAR file in the folder in which you start it, and in the source code in `backend`. Subfolders, such as `samples`, are not read.
2. Start GeoSearch again, or run the command `sync`. A scheduled job that exports files runs `sync` at its end.

> [!TIP]
> Let a job write to a name such as `places.tmp` and rename it to `places.csv` when it is complete. A file that is still being written is then never read.

### Delete all, or use VietMap only

Without places of your own, GeoSearch searches VietMap only:

| To | Do this |
|---|---|
| Delete all places | **Xoá hết dữ liệu** on the page, `delete --all --yes`, or [`DELETE /dataset?confirm=true`](api-reference.md#delete-places). It cannot be undone |
| Disconnect the database and keep its table | Remove `GEOSEARCH_DATABASE_URL` and restart |
| Leave your places out of one search | `sources=vietmap` in the request, or the source **VietMap** on the page |

Files of the import folder stay in all cases: take them out of the folder and use `sync`. After the database is disconnected, places from the time before it are read again from `data/places.json`. Delete this file if you do not want them.

## When data is refused

The command `validate` checks a file and changes nothing. With `--all` it lists every row that cannot be used, otherwise the first 20. After an upload, the page and the API list the first 100, the command `import` the first 10. These are the messages of the commands and the API. The page shows them in Vietnamese.

**Single rows are skipped**, the others are loaded:

| Message | What to do |
|---|---|
| `Id is empty`, `Name is empty` | Fill in the value |
| `Name is longer than 500 characters` | Put only the name there. Other columns can have longer texts |
| `Point is not "lat,lng" …`, `Lat must be a number …` | Write decimal degrees, see [Coordinates](#coordinates) |
| `The row has more values than there are columns …` | Put values that contain the separator into double quotes |

**The whole file is refused**, the places from before stay:

| Message | What to do |
|---|---|
| `The columns Id, Name and Point are required …` | Name them as in [Columns](#columns). The message lists what was found |
| `There is more than one column named …` | Remove or rename one of them |
| `No row can be used …` | Correct the problem in the message. Often `Lat` and `Lng` are the wrong columns |
| `Old .xls files …` | Save it as `.xlsx` without a password |
| `The CSV file is not UTF-8` | Save it as **CSV UTF-8** |
| `Row 7 has text after a closing quote …` | Put the whole value into double quotes and write each quote inside it twice: `"Quán ""Ngon"" Phở"` |
| `Row 7 has a value whose quote is never closed` | Close it, or write a single quote inside the value twice |
| `The JSON is not valid at line 3, column 20 …` | Correct the file there. It must be one array of objects |
| `Maximum upload size exceeded`, `Not enough memory …` | Give the server [more memory](installation-guide.md#requirements), or leave out columns that nobody needs |

## Short forms and synonyms

People type `bv hoa mai`, but your data has `Bệnh Viện Hoa Mai`. The file `synonyms.txt` tells GeoSearch that both mean the same, so that the search finds the place. It is yours to change: add the short name of your brand, its old name, or what people call it.

### What the file already has

GeoSearch comes with the usual short forms of Vietnam, about 50 lines:

<!-- cols: 26 74 -->

| Group | Examples |
|---|---|
| Parts of an address | `q` is `quận`, `p` is `phường`, `tp` is `thành phố`, `tx` is `thị xã` |
| Cities | `hcm` is `hồ chí minh`, `hn` is `hà nội`, `sg` is `sài gòn` and also `thành phố hồ chí minh` |
| Health, education | `bv` is `bệnh viện`, `tyt` is `trạm y tế`, `dh` is `đại học`, `thpt` is `trung học phổ thông` |
| Companies, offices | `cty` is `công ty`, `pgd` is `phòng giao dịch`, `ubnd` is `uỷ ban nhân dân` |
| Other places | `ks` is `khách sạn`, `kcn` is `khu công nghiệp`, `cafe` and `coffee` are `cà phê` |

### Add your own

1. Open the file. Where it is depends on how you run GeoSearch:

   | You use | The file |
   |---|---|
   | A download for Windows, Linux or macOS | `config/synonyms.txt`, beside `geosearch.cmd` or `geosearch.sh` |
   | The source code, also with Docker | `backend/config/synonyms.txt` |
   | The Docker image or the JAR file | Download [synonyms.txt]({{repository}}/releases/download/v{{version}}/synonyms.txt) and put it into a folder `config`, beside `docker-compose.yml` or in the folder in which you start the JAR file |

2. Add one line for each short form at the end, and save the file as UTF-8. The next section shows how to write it.
3. Run the command [`check`](command-line-reference.md#check). When a line is wrong, it says which one. The server does not start with such a file.
4. Start GeoSearch again. With Docker, run `docker compose restart app`.
5. Type the new short form into the search, and see if your places appear.

### How to write a line

There are four kinds. Most examples are for a chain of pharmacies named `Hoa Mai`:

<!-- cols: 24 34 42 -->

| Use it for | Line | What a search finds |
|---|---|---|
| A short form | `nthm => nhà thuốc hoa mai` | `nthm` finds `Nhà Thuốc Hoa Mai Trần Phú`. When your data has the short form, as in `NTHM Lê Lợi`, `nhà thuốc hoa mai` finds that too |
| Several spellings of one word | `cafe, coffee, coffe => cà phê` | Each spelling, also the wrong one, finds `Cà Phê Mai Anh`. `cà phê` finds `The Coffee Garden` |
| Several names for the same thing | `hmp, hoa mai pharma, dược hoa mai` | Each of the three finds the places that are written with any of them |
| A word with several meanings | `sài gòn => sài gòn, thành phố hồ chí minh` | `sài gòn` finds `Khách Sạn Sài Gòn` in Đà Lạt, and also all places in Thành phố Hồ Chí Minh. The other way round, `thành phố hồ chí minh` does not find the hotel |

With `=>`, the left side is what people write, one form or several with commas between them, and the right side is what they mean. Without `=>`, all names are equal.

### Rules for the file

- **Capital letters and accents do not matter.** `NTHM` and `nthm` are the same, and `ha noi` is `hà nội`.
- **Numbers need no line.** `q => quận` also covers `q5`, `Q.5` and `q 05`. The short form of a unit only counts before a number or a name.
- **A line can use other short forms.** `bvhm => bv hoa mai` works, because `bv` is known.
- **Write each short form in one line only.** If the file has it already, change that line.
- **To keep words as they are,** write them on both sides. With `tp mart => tp mart`, the shop `TP Mart` is not read as a city.
- **Unfinished short forms work too.** `cof` finds `cà phê`, because it can only become `coffee`.
- **Comments** start with `#` and have a line of their own. Inside a name, write `\,` for a comma and `\#` for a number sign.

> [!NOTE]
> The file is for your own places. VietMap gets the text as it was typed, and has short forms of its own.

Without the file, GeoSearch uses a copy of the original one that is built into the program. The log after the start and the command `check` say which one is used. The format is that of Apache Solr, which [Elasticsearch](https://www.elastic.co/docs/reference/text-analysis/analysis-synonym-graph-tokenfilter) reads too, so a list that you already have can be used.

## PostgreSQL

GeoSearch reads the table `places` of a PostgreSQL database into memory and writes changes to it. The table is then the only place where they are kept: no file is written.

### Connect your database

1. Create the [table](#database-table) `places`, or a view with that name, and a user. For searching, `SELECT` is enough:

   ```sql title="A user that may search and change the places"
   CREATE ROLE geosearch LOGIN PASSWORD 'choose-a-password';
   GRANT SELECT, INSERT, UPDATE, DELETE ON places TO geosearch;
   ```

2. Set the address and start GeoSearch again. Over a network, add `?sslmode=require`:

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

### Database table

```sql title="docker/db/schema.sql in the source code"
CREATE TABLE places (
    id      text PRIMARY KEY,
    name    text NOT NULL,
    address text,
    lat     numeric(9, 6) NOT NULL CHECK (lat BETWEEN -90 AND 90),
    lng     numeric(9, 6) NOT NULL CHECK (lng BETWEEN -180 AND 180),
    payload jsonb
);
```

- **Your own table** or a view works too when it is named `places` and has the [columns](#columns) for id, name and position. All its columns are [returned for one place](api-reference.md#read-a-place).
- **`payload`** keeps uploaded columns that the table does not have. Without it, such an upload is refused.
- **Several names for one place** need a table without a primary key on `id`. When such a place is changed, all its rows are written anew, so send every column.
- **Ids** must not start or end with a space.

### PostgreSQL in Docker

The [source code with Docker](installation-guide.md#build-it-with-docker) includes a PostgreSQL with the table already created. It is only reachable from GeoSearch. To turn it on, copy `docker/.env.example` to `docker/.env`, write a password into it, and run `docker compose up -d`. GeoSearch then uses this database, whatever `backend/.env` says:

```ini title="docker/.env"
POSTGRES_PASSWORD=choose-letters-and-digits
COMPOSE_PROFILES=${POSTGRES_PASSWORD:+db}
```

The second line is already in the template. It starts the database when there is a password.
