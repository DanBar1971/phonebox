#!/usr/bin/env bash
set -euo pipefail
if [ "$(id -u)" -eq 0 ]; then echo "Run as the normal Linux user, not root."; exit 1; fi
cd -- "$(dirname -- "$0")"
test -f PhoneBoxAgent
if curl -fsS --max-time 2 http://127.0.0.1:8765/api/info >/dev/null 2>&1 && ! systemctl --user is-active --quiet alien-nexo-control-deck.service; then
  echo "Port 8765 already in use. Stop the original PhoneBox agent first."; exit 1
fi
root="${XDG_DATA_HOME:-$HOME/.local/share}/AlienNexoControlDeck/app"
systemctl --user stop alien-nexo-control-deck.service 2>/dev/null || true
mkdir -p "$root" "$HOME/.config/systemd/user"
if [ "$(realpath .)" != "$(realpath "$root")" ]; then cp -a . "$root/"; fi
chmod +x "$root/PhoneBoxAgent"
cat > "$HOME/.config/systemd/user/alien-nexo-control-deck.service" <<'UNIT'
[Unit]
Description=ALIEN NEXO Control Deck (PhoneBox-based agent)
After=network-online.target
[Service]
Type=simple
ExecStart="%h/.local/share/AlienNexoControlDeck/app/PhoneBoxAgent"
Restart=on-failure
RestartSec=5
[Install]
WantedBy=default.target
UNIT
# Account for XDG_DATA_HOME overrides and reject newline/quote paths.
case "$root" in *\"*|*$'\n'*) echo "Unsupported install path"; exit 1;; esac
python3 - "$root" "$HOME/.config/systemd/user/alien-nexo-control-deck.service" <<'PY'
import sys,pathlib
p=pathlib.Path(sys.argv[2])
exe=(sys.argv[1]+'/PhoneBoxAgent').replace('\\','\\\\').replace('%','%%').replace('$','$$')
p.write_text(p.read_text().replace('%h/.local/share/AlienNexoControlDeck/app/PhoneBoxAgent',exe))
PY
systemctl --user daemon-reload
systemctl --user enable --now alien-nexo-control-deck.service
echo "ALIEN NEXO Control Deck: http://127.0.0.1:8765"
echo "Remote setup: ssh -L 8765:127.0.0.1:8765 USER@NEXO_IP"
echo "For boot without login, optionally: sudo loginctl enable-linger $(id -un)"
