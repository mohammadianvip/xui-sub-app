#!/usr/bin/env bash
# TechnoVPN one-command installer (run on the server that hosts your 3x-ui panel):
#   bash <(curl -fsSL https://raw.githubusercontent.com/mohammadianvip/xui-sub-app/main/install.sh)
# Re-running it updates the app and keeps all your data (folder: /opt/technovpn/data).
set -euo pipefail
REPO="${REPO:-https://github.com/mohammadianvip/xui-sub-app.git}"
[ -n "${GH_TOKEN:-}" ] && REPO="https://${GH_TOKEN}@github.com/mohammadianvip/xui-sub-app.git"
DIR="${DIR:-/opt/technovpn}"; PORT="${PORT:-8080}"; NAP="${NAP:-0.03}"
[ "$(id -u)" = 0 ] || { echo "Please run as root (sudo -i)."; exit 1; }
step() { printf '\n\033[1;38;2;110;200;255m[%s]\033[0m %s\n' "$1" "$2"; }

if ! command -v git >/dev/null || ! command -v curl >/dev/null; then
  step 1 "Installing git and curl"; apt-get update -qq && apt-get install -y -qq git curl
fi
if ! command -v docker >/dev/null; then step 2 "Installing Docker"; curl -fsSL https://get.docker.com | sh; fi
step 3 "Downloading TechnoVPN"
if [ -d "$DIR/.git" ]; then git -C "$DIR" pull -q; else git clone -q --depth 1 "$REPO" "$DIR"; fi
cd "$DIR"
step 4 "Building and starting (about 1-3 minutes)"
PORT="$PORT" docker compose up -d --build >/dev/null 2>&1 || PORT="$PORT" docker compose up -d --build
if command -v ufw >/dev/null && ufw status 2>/dev/null | grep -q "Status: active"; then ufw allow "$PORT/tcp" >/dev/null; fi

step 5 "Waiting for the panel"
for _ in $(seq 1 60); do curl -fs -m 2 "http://127.0.0.1:$PORT/setup/info" >/dev/null 2>&1 && break; sleep 1; done
INFO="$(curl -fs -m 3 "http://127.0.0.1:$PORT/setup/info" || true)"
[ -n "$INFO" ] || { echo "Server did not start. Check: cd $DIR && docker compose logs"; exit 1; }
IP="$(curl -fs -m 5 https://api.ipify.org 2>/dev/null || hostname -I | awk '{print $1}')"

# typed text with a sky-blue -> violet gradient
fx() { local t="$1" n=${#1} i r g b; for ((i = 0; i < n; i++)); do
    r=$((110 + 45 * i / (n > 1 ? n - 1 : 1))); g=$((200 - 60 * i / (n > 1 ? n - 1 : 1))); b=255
    printf '\033[1;38;2;%d;%d;%dm%s' "$r" "$g" "$b" "${t:i:1}"; sleep "$NAP"; done; printf '\033[0m\n'; }
bar() { printf '\033[38;2;110;200;255m┃\033[0m  '; }
echo; printf '\033[38;2;110;200;255m┏━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\033[0m\n'
bar; fx "T E C H N O V P N"
bar; printf 'Created by : \033[1;38;2;155;140;255mTechnoVPN\033[0m\n'
bar; echo
bar; printf 'Panel URL  : \033[1m%s\033[0m\n' "http://$IP:$PORT"
if echo "$INFO" | grep -q '"fresh":true'; then
  bar; printf 'Username   : \033[1madmin\033[0m   (default)\n'
  bar; printf 'Password   : \033[1madmin\033[0m   (default)\n'
  bar; echo
  bar; printf '\033[1;38;2;255;107;122m* You MUST change the password on first login.\033[0m\n'
else
  bar; echo "Already set up - sign in with your own username and password."
fi
printf '\033[38;2;110;200;255m┗━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\033[0m\n'
echo "Update: run this command again.  Data folder: $DIR/data"
