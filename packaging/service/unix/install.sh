#!/bin/sh
# Starts GeoSearch together with this Linux machine or Mac, from the folder in which it is:
#   sudo ./service/install.sh                it runs as you
#   sudo ./service/install.sh --user name    it runs as this user, who must be able to write into the folder
# uninstall.sh undoes it.
set -eu

fail() {
    echo "$1" >&2
    exit 1
}

system="$(uname -s)"
folder="$(cd "$(dirname "$0")/.." && pwd -P)"

as_user() {
    case "$system" in
        Linux) runuser -u "$user" -- "$@" ;;
        *) sudo -u "$user" "$@" ;;
    esac
}

case "${1:-}" in
    "") user="${SUDO_USER:-}" ;;
    --user) user="${2:-}" ;;
    *) fail "Unknown option $1. Use --user name" ;;
esac
[ "$(id -u)" = 0 ] || fail "This needs the rights of an administrator: sudo ./service/install.sh"
# As root, a mistake or an attack could change the whole machine.
[ -n "$user" ] && [ "$user" != root ] || fail "Name the user who runs GeoSearch, not root: --user name"
id "$user" >/dev/null 2>&1 || fail "There is no user $user"

case "$system" in
    Linux)
        [ -d /run/systemd/system ] \
            || fail "This needs systemd. On this Linux, set up a service of its own that runs $folder/geosearch.sh as $user"
        ;;
    Darwin)
        case "$folder" in
            /Users/*/Desktop* | /Users/*/Documents* | /Users/*/Downloads*)
                fail "macOS keeps services out of $folder. Move GeoSearch to another folder, such as ~/geosearch" ;;
        esac
        ;;
    *) fail "This is for Linux with systemd and for macOS" ;;
esac
[ -x "$folder/geosearch.sh" ] && [ -d "$folder/runtime" ] || fail "This is not the folder of a GeoSearch download: $folder"
# These would have another meaning in the files below.
case "$folder" in *[\"\'\\%\$\&\<\>]*) fail "Move GeoSearch to a folder without special characters: $folder" ;; esac
as_user test -x "$folder" || fail "$user cannot reach $folder. Move it out of the home folder, for example below /opt"
# The files inside belong to root when it was once started with sudo.
for path in "$folder" "$folder/logs" "$folder/logs/geosearch.log" "$folder/data" "$folder/data/places.json"; do
    [ ! -e "$path" ] || as_user test -w "$path" \
        || fail "$user cannot write into $path. Change the owner: sudo chown -R $user '$folder'"
done

# One that was started by hand would keep the port.
as_user "$folder/geosearch.sh" stop >/dev/null 2>&1 || true
# What a server writes there when it is ready.
rm -f "$folder"/logs/geosearch-*.pid
# It has the keys.
if [ -f "$folder/.env" ]; then
    chown "$user" "$folder/.env"
    chmod 600 "$folder/.env"
fi

if [ "$system" = Linux ]; then
    cat > /etc/systemd/system/geosearch.service <<EOF
[Unit]
Description=GeoSearch
After=network-online.target
Wants=network-online.target

[Service]
User=$user
WorkingDirectory=$folder
ExecStart="$folder/geosearch.sh"
SuccessExitStatus=143
Restart=on-failure
RestartSec=5
TimeoutStopSec=40
NoNewPrivileges=true
PrivateTmp=true
# For a port below 1024, such as 80.
AmbientCapabilities=CAP_NET_BIND_SERVICE

[Install]
WantedBy=multi-user.target
EOF
    # Files that were moved from a home folder keep its label, with which SELinux does not let systemd start them.
    if command -v restorecon >/dev/null; then restorecon -R "$folder" || true; fi
    systemctl daemon-reload
    systemctl enable --quiet geosearch
    systemctl restart geosearch
    messages="journalctl -u geosearch"
else
    plist=/Library/LaunchDaemons/geosearch.plist
    cat > "$plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>geosearch</string>
  <key>UserName</key><string>$user</string>
  <key>ProgramArguments</key>
  <array><string>$folder/geosearch.sh</string></array>
  <key>RunAtLoad</key><true/>
  <key>KeepAlive</key><true/>
  <key>ExitTimeOut</key><integer>40</integer>
  <key>ProcessType</key><string>Interactive</string>
</dict>
</plist>
EOF
    chown root:wheel "$plist"
    chmod 644 "$plist"
    launchctl bootout system/geosearch 2>/dev/null || true
    # It returns before the server has ended, and until then the new one is refused.
    for _ in $(seq 45); do
        launchctl print system/geosearch >/dev/null 2>&1 || break
        sleep 1
    done
    launchctl bootstrap system "$plist"
    messages="$folder/logs/geosearch.log"
fi

echo "GeoSearch starts with this machine from now on, as $user. Waiting until it is ready ..."
for _ in $(seq 120); do
    for ready in "$folder"/logs/geosearch-*.pid; do
        port="${ready##*-}"
        [ ! -f "$ready" ] || { echo "It is ready: http://localhost:${port%.pid}"; exit 0; }
    done
    [ "$system" != Linux ] || systemctl is-active --quiet geosearch || break
    sleep 1
done
echo "It is not ready. This is what the command check finds:" >&2
as_user "$folder/geosearch.sh" check >&2 || true
fail "Its messages: $messages"
