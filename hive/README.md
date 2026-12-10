# ALIEN NEXO CONTROL DECK 0.1.0 — THE HIVE MONITOR

PhoneBox Lite-based Android panel and Linux agent. Original PhoneBox MIT license and credits retained. Early test build, read-only HIVE monitoring by default. No changes to the existing NEXO services.

## Linux (Debian 13, x64 on the Acer; arm64 for compatible Pi Linux)

Extract the matching tar.gz in a new folder. Run `bash install-linux.sh` as your regular user (requires Python 3, curl, systemd user session). It installs a separate user service and separate configuration in ~/.config/AlienNexoControlDeck. Stop the original PhoneBox first if it uses port 8765. For headless boot, optionally enable linger as the installer explains. No root required for normal operation. Settings: http://127.0.0.1:8765. For remote configuration use SSH port forwarding: `ssh -L 8765:127.0.0.1:8765 USER@NEXO_IP`, then open that local URL in your computer's browser.

## MQTT (existing ALIEN HIVE)

Settings > General > MQTT: enter the existing broker address, port and a read-only account; TLS if available, test, enable and save. Eight subscriptions are prefilled (fresh install). Existing topics from ALIEN-CORE-NEXO docs: NEXO/HIVE/{nexo,mnemo,logos}/telemetry and /availability. Whole JSON mapped to hive.<node>; availability to hive.<node>.availability. No credentials in the APK. No MQTT commands are configured. Vision uses proposed NEXO/HIVE/vision topics and is unavailable until an actual compatible publisher is configured. No changes to broker or node publishers are performed. The node JSON must include schema nexo.hive.telemetry.v1, node, Unix ts in seconds, cpu_percent, ram_percent, disk_percent, cpu_temp_c; optional RAM capacity, swap, disk free, data free, uptime and failed services. Data older than 90 seconds is discarded visually, not shown as live. The chart is a session history, not persistent. No AI model metrics or SMART data yet.

## Android

Install ALIEN-NEXO-Control-Deck-0.1.0.apk. Uses the original app ID to keep USB and Wi-Fi pairing compatible. Debug-signed test APK: if the previous Lite APK has a different signature, Android may require uninstalling it first (loses local pairings). Never disable Play Protect. Enable Wi-Fi pairing in the agent settings, save/restart, pair by QR. The phone must reach the agent LAN address and port; settings remain loopback. Auto update is off and the repo is the fork. Do not select upstream install/update actions. The original widgets remain available in the visual editor. The first page uses the four HIVE node cards; detail pages use the native chart engine and rings; theme Terminal, change in settings.

## Verification

Run the GitHub Actions workflow for APK and Linux packages. APK permission and signature checks, x64 server smoke test and layout checks. Real-device installation and MQTT broker connection must be validated on site. Version 0.1.0 identifies this package; internal upstream protocol version remains 0.11.0.
