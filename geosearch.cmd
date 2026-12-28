@echo off
rem Starts GeoSearch, Ctrl+C stops it. With a command it runs that one: .\geosearch.cmd help
rem A download has its own Java. In the source code this uses the server that start.ps1 has built.
setlocal DisableDelayedExpansion
rem Java for Windows loses letters such as those of Vietnamese in arguments, but not in variables.
set GEOSEARCH_CLI_ARGS=%*
set "GEOSEARCH_CLI_DIR=%CD%"
set GEOSEARCH_CLI_NAME=.\geosearch.cmd
set "started=%cmdcmdline:"=%"
rem Settings, import and data are next to this file.
cd /d "%~dp0"
set program=runtime\bin\java.exe
set jar=geosearch.jar
if exist runtime goto found
if not exist backend goto alone
cd backend
set jar=target\geosearch.jar
if not exist %jar% echo The server is not built yet. Run this first: powershell -ExecutionPolicy Bypass -File start.ps1& exit /b 1
set program=java
if defined JAVA_HOME set "program=%JAVA_HOME%\bin\java.exe"
:found
set java="%program%" -XX:MaxRAMPercentage=75 -XX:+UseStringDeduplication -XX:+ExitOnOutOfMemoryError -jar %jar%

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

:alone
rem As when it is opened inside the ZIP file.
echo The other files of GeoSearch are not here. Unpack the whole ZIP file, then start geosearch.cmd in the new folder
if /i "%started:~-5%"==".cmd " pause
exit /b 1

:folder
rem Java for Windows does not start from a path with letters such as those of Vietnamese.
if "%program%"=="runtime\bin\java.exe" (
    %program% -version >nul 2>&1 || echo Java cannot start from this folder. Move GeoSearch to a path with English letters only
)
exit /b 0
