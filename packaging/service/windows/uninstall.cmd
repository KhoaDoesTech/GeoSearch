@echo off
rem Double-click it: stops GeoSearch, which then does not start together with Windows any more. All files stay.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0service.ps1" -Uninstall
