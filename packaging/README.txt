GeoSearch: hybrid autocomplete over your own places and VietMap, in one ranked list

START
  1. Windows:       start geosearch.cmd
     Linux, macOS:  run ./geosearch.sh in a terminal
     Nothing has to be installed. Ctrl+C stops the server.
  2. Open http://localhost:8080 in a browser. The server has no places yet:
     press "Nạp file" and choose import/samples/places-basic.xlsx (100 made-up places).
  3. Type "tran phu".
  The API reference is on http://localhost:8080/scalar

IF IT DOES NOT START
  Windows          The path of this folder needs English letters only, such as C:\GeoSearch.
  macOS            Open System Settings > Privacy & Security, press "Open Anyway" and start it again.
                   See https://support.apple.com/en-us/102445
  Anything else    The command "check" says what is wrong: .\geosearch.cmd check or ./geosearch.sh check

NEXT STEPS
  Your own data    Load your file on the page, or put it into the folder "import" and start GeoSearch again.
                   Columns: Id, Name, Address, Point. Point is "lat,lng", such as 10.757,106.676
  After a restart  Your places are still there: they are saved in data/places.json and read into memory again.
                   To start empty, stop GeoSearch and delete that file. To never save them, write
                   GEOSEARCH_DATA_DIR= with nothing behind it into .env.
  PostgreSQL       Set GEOSEARCH_DATABASE_URL in .env. Places are then kept in your table only, not in a file.
                   The table is described in chapter 3 of the documentation.
  VietMap only     Press "Xoá hết dữ liệu" on the page Dữ liệu, or run: .\geosearch.cmd delete --all --yes
                   Places of files in the folder "import" stay: take the files out and start GeoSearch again.
  Settings         Copy .env.example to .env, edit it and start GeoSearch again.
  VietMap          Register for a key on https://maps.vietmap.vn/console-v2/register
                   Write the "Services" key into .env as VIETMAP_API_KEY.
  Other devices    First set GEOSEARCH_ADMIN_KEY in .env. Then open the address of this computer on the phone,
                   for example http://192.168.1.20:8080
  Update           Unpack the new version and copy "import", "data" and .env into it.

DOCUMENTATION
  docs/GeoSearch-Documentation.pdf
                   One document for everyone: the web page, your data, installation, settings, commands,
                   the API with code samples, architecture and test results. Chapter 1 says which part you need.

License: Apache License 2.0, see LICENSE and NOTICE.
