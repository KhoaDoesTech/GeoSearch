@echo off
rem Starts GeoSearch with its own Java runtime, Ctrl+C stops it. With a command it runs that one: geosearch.cmd help
setlocal DisableDelayedExpansion
rem Java for Windows loses letters such as those of Vietnamese in arguments, but not in variables.
set GEOSEARCH_CLI_ARGS=%*
set "GEOSEARCH_CLI_DIR=%CD%"
set "started=%cmdcmdline:"=%"
rem Settings, import and data are next to this file.
cd /d "%~dp0"
set java=runtime\bin\java.exe -XX:MaxRAMPercentage=75 -XX:+UseStringDeduplication -XX:+ExitOnOutOfMemoryError -jar geosearch.jar

if not defined GEOSEARCH_CLI_ARGS goto server
rem UTF-8 while the command runs, so that the console shows every letter.
set codepage=
for /f "tokens=2 delims=:." %%c in ('chcp 2^>nul') do set codepage=%%c
chcp 65001 >nul 2>&1
%java%
set result=%errorlevel%
if defined codepage chcp %codepage% >nul 2>&1
if not "%result%"=="0" call :folder
exit /b %result%

:server
%java%
set result=%errorlevel%
if not "%result%"=="0" call :folder
rem After a double click the window would close before the reason of a failed start can be read.
if not "%result%"=="0" if /i "%started:~-5%"==".cmd " pause
exit /b %result%

:folder
rem Java for Windows does not start from a path with letters such as those of Vietnamese.
runtime\bin\java.exe -version >nul 2>&1 || echo Java cannot start from this folder. Move GeoSearch to a path with English letters only, such as C:\GeoSearch
exit /b 0
