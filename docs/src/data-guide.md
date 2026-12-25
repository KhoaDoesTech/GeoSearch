# Your data

## Your table

Prepare your places as a table, in Excel, CSV, JSON or PostgreSQL. The standard table has the columns `Id`, `Name`, `Address` and `Point`. All others are your own.

![A table with two places](images/columns.svg)

> [!WARNING]
> Searching needs no key, and results contain **every** column of your data. Do not load columns that users must not see, such as internal notes or personal data.

### Columns

| Column | Content | Other accepted names |
|---|---|---|
| `Id` | Your own identifier, which never changes, such as a shop number. Not the row number | mã |
| `Name` | The name that users search for | tên |
| `Address` | Optional. Needed to search by address and to filter by area | địa chỉ |
| `Point` | Latitude and longitude in one column: `10.757,106.676` | coordinates, tọa độ |
| `Lat`, `Lng` | The position in two columns, if you have no `Point` | latitude, vĩ độ, lon, long, longitude, kinh độ |
| `CityId`, `DistId`, `WardId` | Optional. VietMap ids of province, district and ward. They count instead of the address | |
| Any other | Optional. Kept and returned in `payload` with every result | |

- In names of columns, capital letters, accents, spaces, `_` and `-` do not matter. `Toạ độ` and `toa_do` are the same.
- Empty rows are ignored and do not count. Spaces around a value are removed, also invisible ones.
- Ids are text: `007` and `7` are two places. In a database, the type of the column decides.
- A place with several names has one row for each name, all with the same `Id`. It is found by each name and returned once. Load all its rows together, because a new upload of an `Id` replaces them.

### Names

Write a name as users search for it, with the brand: `Hoa Mai Trần Phú` instead of `SG001 - CN Trần Phú`. Codes and remarks belong into columns of their own, which are returned in `payload`.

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

Write the address from the smallest part to the largest, separated by commas, and always with the province. Short forms such as `P.4`, `Q5` and `TP.HCM` are understood.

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
| Rows in one file, request or database table | 1,000,000 |
| Columns | 500 |
| Size of one upload | 50 MB, about 300,000 rows. The administrator can [change it](configuration-reference.md#data) |
| Places in total | Set by the [memory of the server](deployment-guide.md#requirements) |

## Load and update

![Where places come from and where changes are kept](images/data-sources.svg)

| Way | Use it when |
|---|---|
| Web page | A person [maintains the places](user-guide.md#manage-your-data) |
| [Commands](command-line-reference.md) | A scheduled job loads an export: `validate`, then `import` |
| Import folder | Another system can write its files to the server. GeoSearch never changes them |
| API | Another system [sends every change](integration-guide.md#keep-your-data-up-to-date) |
| PostgreSQL | The places are already in a database, or several servers share them |

The ways can be combined. When the same `Id` comes from several of them, a place in PostgreSQL, or one that was added on the page or through the API, counts instead of the one in the import folder. Inside the folder, the file whose name comes last counts.

### Add or replace

![What happens to the places that are already loaded](images/add-or-replace.svg)

- With a database, **Replace all** deletes rows of your table, so the API and the command `import` ask for a confirmation. The page always asks.
- A place of the import folder can only be deleted in its file.
- Changes in the import folder or directly in the database are not noticed by themselves. Use **Đọc lại dữ liệu** on the page or the command `sync` after them.
- Searches continue while data is loaded. An upload that fails changes nothing.

### Delete all, or use VietMap only

Without places of your own, GeoSearch searches VietMap only:

| To | Do this |
|---|---|
| Delete all places | **Xoá hết dữ liệu** on the page, `delete --all --yes`, or [`DELETE /dataset?confirm=true`](api-reference.md#delete-places). It cannot be undone |
| Disconnect the database and keep its table | Remove `GEOSEARCH_DATABASE_URL` and restart |
| Leave your places out of one search | `sources=vietmap` in the request, or the source **VietMap** on the page |

Files of the import folder stay in all cases: take them out of the folder and use `sync`. After the database is disconnected, places from the time before it are read again from `data/places.json`. Delete this file if you do not want them.

## Database table

GeoSearch reads the table `places` of a PostgreSQL database into memory and writes changes to it. The table is then the only place where they are kept: no file is written. [Your own PostgreSQL](deployment-guide.md#your-own-postgresql) describes the connection.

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

- **Your own table** or a view works too when it is named `places` and has the [columns](#columns) for id, name and position. All its columns are returned in the results.
- **`payload`** keeps uploaded columns that the table does not have. Without it, such an upload is refused.
- **Several names for one place** need a table without a primary key on `id`. When such a place is changed, all its rows are written anew, so send every column.
- **Ids** must not start or end with a space.
- **A user that may only read** is enough for searching. Changes are then refused.

## When data is refused

The command `validate` checks a file and changes nothing. With `--all` it lists every row that cannot be used, otherwise the first 20. After an upload, the answer lists the first 100. These are the messages of the commands and the API. The page shows them in Vietnamese.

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
| `Maximum upload size exceeded` | Split the file, or have the limit raised |
