@echo off
rem Double-click it: from now on GeoSearch starts together with Windows, also when nobody signs in.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0service.ps1"
