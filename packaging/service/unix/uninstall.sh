#!/bin/sh
# Stops GeoSearch, which then does not start together with this machine any more. All files of GeoSearch stay.
#   sudo ./service/uninstall.sh
set -eu

[ "$(id -u)" = 0 ] || { echo "This needs the rights of an administrator: sudo ./service/uninstall.sh" >&2; exit 1; }
case "$(uname -s)" in
    Darwin) service=/Library/LaunchDaemons/geosearch.plist ;;
    *) service=/etc/systemd/system/geosearch.service ;;
esac
[ -f "$service" ] || { echo "GeoSearch does not start with this machine, there is nothing to undo"; exit 0; }
case "$service" in
    *.plist)
        launchctl bootout system/geosearch 2>/dev/null || true
        rm -f "$service"
        ;;
    *)
        systemctl disable --quiet --now geosearch
        rm -f "$service"
        systemctl daemon-reload
        ;;
esac
echo "GeoSearch was stopped and does not start with this machine any more"
