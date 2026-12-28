GeoSearch: hybrid autocomplete over your own places and VietMap, in one ranked list

WINDOWS
  Start            Double-click geosearch.cmd. The server runs as long as its window is open.
                   The path of this folder needs English letters only, such as D:\GeoSearch
  Stop             Close the window or press Ctrl+C in it. Without a window: .\geosearch.cmd stop
  With Windows     Double-click service\install.cmd to start GeoSearch together with Windows.
                   Do it again after a change of the settings. service\uninstall.cmd undoes it.

LINUX, MACOS
  Start            Run ./geosearch.sh in a terminal. The server runs as long as the terminal is open.
                   When macOS blocks it: System Settings > Privacy & Security, "Open Anyway", start again.
  Stop             Ctrl+C, or ./geosearch.sh stop in another terminal
  With the machine Run sudo ./service/install.sh to start GeoSearch together with the machine.
                   Do it again after a change of the settings. sudo ./service/uninstall.sh undoes it.

FIRST STEPS
  1. Open http://localhost:8080 in a browser. The server has no places yet:
     press "Nạp file" and choose import/samples/places-basic.xlsx (100 made-up places).
  2. Type "tran phu".
  The API reference is on http://localhost:8080/scalar

  If something is wrong, the command "check" says what: .\geosearch.cmd check or ./geosearch.sh check

NEXT STEPS
  Your own data    Load your file on the page, or put it into the folder "import" and start GeoSearch again.
                   Columns: Id, Name, Address, Point. Point is "lat,lng", such as 10.757,106.676
  Settings         Copy .env.example to .env, edit it and start GeoSearch again.
  VietMap          Register for a key on https://maps.vietmap.vn/console-v2/register
                   Write the "Services" key into .env as VIETMAP_API_KEY.
  Other devices    First set GEOSEARCH_ADMIN_KEY in .env. Then open the address of this computer on the phone,
                   for example http://192.168.1.20:8080
  Synonyms         Short forms and synonyms are in config/synonyms.txt. Change the file and start GeoSearch again.
  PostgreSQL       Set GEOSEARCH_DATABASE_URL in .env. Places are then kept in your table, not in a file.

YOUR FILES
  data/places.json Places that were added on the page or through the API. Without this file GeoSearch starts empty.
  import, config   Your data files, and the short forms
  .env             Your settings
  Update           Undo the start with the machine and stop GeoSearch. Unpack the new version into a new folder,
                   copy these files into it, and set up the start with the machine there.
  Remove           Undo the start with the machine, stop GeoSearch and delete this folder.

DOCUMENTATION
  docs/GeoSearch-Documentation.pdf, with a section for each system in the chapter Installation

License: Apache License 2.0, see LICENSE and NOTICE.
