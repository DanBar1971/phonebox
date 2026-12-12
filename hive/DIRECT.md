# ALIEN HIVE DIRECT v0.2.0
Standalone monitoring APK, based on PhoneBox MIT graphics. No Linux service, server, QR pairing or Internet needed after installation. Android 5+ (current WebView recommended).
Install, tap MQTT, enter existing Mosquitto address, port, read-only user and password. TLS uses system certificate trust and hostname verification. Without TLS use only a trusted LAN. Credentials are in Android private app preferences (not exposed to WebView; not hardware-encrypted). No publish actions. Fixed subscriptions NEXO/HIVE/{nexo,mnemo,logos,vision}/{telemetry,availability}; broker ACL should allow reads only of these topics. Vision only if compatible publisher exists. No extra agents or broker changes included. Uses existing v1 JSON schema, stale limit 90 seconds; history is session-only. Native Android connection retries while visible, disconnects when paused. Dashboard has four node cards, detail pages, Matrix/Depth-style toggle, landscape and keep-screen-on. Not the original PhoneBox layout editor. Separate package pt.alien.nexo.hivedirect. Debug-signed test build; not a stable release key. Real-device/broker verification remains necessary.

## 0.2.1 — Existing Vision MQTT
No Vision update required. Subscribe to alien_vision/nexo/health, alien_vision/stats and alien_vision/available (prefix configurable; use frigate only if compatibility mode). Read-only ACL must permit these topics. Recording storage MiB converted to GiB; CPU temperature and RAM capacity are not provided by these messages, so not fabricated. Vision freshness 180–900 seconds depending on interval. Fixed overlapping gauge labels on short landscape screens.

## 0.2.2 — Vision diagnostics
New installations default to the confirmed Dell prefix `frigate`; existing user settings are preserved. Vision details show broker address, prefix, MQTT SUBACK, received/accepted/rejected counters and most recent topic/rejection reason (never credentials or raw messages). The Dell stats fixture was taken from an actual MQTT subscription. No changes to Vision or Mosquitto. If the broker silently filters a client due to ACLs, subscription acknowledgement alone cannot prove access.

## 0.2.3 — Permanent Android signing
The package name remains `pt.alien.nexo.hivedirect`. Set repository Actions secret `HIVE_ANDROID_SIGNING` to the private JSON bundle supplied to the owner, containing `keystore_base64` and `password`. Never commit the bundle. Release workflow fails if missing and checks certificate SHA-256 `9b7dba60fb7c84ebb4cf94d4c5a1221e31474cc4fbd0293bcf60bf2ef76647c0` before artifact publication. Old debug APKs were signed with ephemeral runners' keys and require one final uninstall before installing a permanently signed APK; later builds retain app settings through upgrades. Preserve the private key backup securely. No functional server or MQTT changes in this release.

## 0.2.4 — Independent Vision telemetry sources
Raw stats and health are stored independently and merged only while fresh. Missing/null fields in health cannot erase CPU/RAM from raw stats. Overview distinguishes initial publication wait from missing data; detailed counters distinguish stats and health. CI tests both the real Dell fixture and actual local Mosquitto MQTT delivery through the Android JVM feed. No changes to server or broker on site. Existing permanent signing retained.

## 0.2.5 — Clock and automatic screen rotation
PhoneBox-style local digital clock with seconds and Portuguese date on the left of the HIVE overview; CPU/RAM/DISK cards, with camera count in the Vision footer. Actual temperature remains on the three individual node detail pages, not on the overview. Vision detail substitutes active cameras for unavailable CPU temperature. Rotation cycles HIVE, NEXO, MNEMO, LOGOS, VISION, default 60 seconds; configure 0 (off) or 10–3600 seconds in MQTT settings. Manual page selection resets the timer; settings dialog pauses rotation; changing only the rotation interval does not reconnect MQTT. Rotation mitigates static-screen wear but does not prevent burn-in. Same permanent signing key and existing MQTT settings.

## 0.2.6 — Unified dashboard and HA weather
Six aligned cards share the same node frame, spacing and theme. Compact left clock and weather tiles, with weather icon and temperature only. CPU temperature is retained in the NEXO/MNEMO/LOGOS overview footer and detail; VISION retains its camera count. Gear-only configuration, Connected status and no redundant footer. Optional read-only retained MQTT topic NEXO/HIVE/weather expects {schema:'nexo.hive.weather.v1',ts:Unix seconds,temperature_c:number,condition:HA weather state}; rejects stale (>20 minutes), invalid or out-of-range data. HA publisher separate. Permanent APK signature preserved.

## 0.2.7 — Quinta energy
Alien emblem, three aligned overview utility tiles, fixed 0–16 A general current gauge (actual value not clipped), separate framed metric histories and compact status panels. ENERGIA participates in normal automatic rotation. Exact known energy MQTT topics only, validated finite numeric payloads; last retained samples labelled RETIDO, live reception is marked old after 5 minutes (last value remains visible in muted colour), graph history session-only. Solar 1/2/3 and total current and power, general/casa/mara/lavandaria and WC Mara current/voltage/energy (unit not yet confirmed). Solar 3 has no verified live source in HA; retained data is not claimed live. No writes from app. Same signing key.

Header uses the user-supplied alien image, cropped to its green emblem and halo, embedded locally.

## 0.2.8 — Energy circles and full-screen configuration
Seven circuit cards only; general 0–16 A gauge enlarged. Per-location exact MQTT prefixes, default homeassistant/energy, solar homeassistant/solar_energy and EDP signed power homeassistant/energy/edp_power. Default legacy live fallback for existing Portuguese topics, no fallback for explicit overrides. Retained/old status visible; no fake units or monthly billing values. Full-screen native settings columns; scroll only for smaller screens/keyboard. Permanent signature unchanged.

## 0.2.9 — Swipe navigation, Solar Total and EDP Glow
Horizontal swipe cycles pages in either direction and resets automatic rotation. Two-tab full-screen settings with larger boxed inputs and masked password. Default Solar prefix homeassistant/energy/solar_total supports current and watts/potencia/power; prior explicit Portuguese prefix remains supported. EDP default homeassistant/energy/edp/watts replaces obsolete retained edp_power; watts measured by HA Glow pulse meter, amps shown as approximate |W|/230 assuming PF=1 and nominal 230 V, not measured RMS current. Separate HA publisher mirrors real Solar Total current/potencia and EDP watts every five seconds, retain, no device control. Legacy default overrides migrated; custom topics preserved. Same signature and CI Maven mirror.

## 0.2.10 — Vision accelerators
Remove camera counts from the UI; VISION detail shows CPU/RAM/DISK/GPU/CORAL/IA. GPU uses actual busiest reported GPU utilization from gpu_usages, accepting numeric percent strings, never substituting CPU. CORAL shows inference latency in ms (0–50 display scale); IA shows detection FPS (0–50 display scale), not hardware usage. Overview footer shows all three. Missing GPU remains unavailable until Frigate publishes usage; no changes to Dell or hardware acceleration. Same signing and CI tests.

## 0.2.11 — VISION 0.1.94 telemetry
Subscribe read-only to <prefix>/alien/telemetry in addition to stats and health. Accept both health schemas and normalized GPU percentages; display Neural Live metrics for up to 120 seconds after the source sample, independently of other metrics. Missing hardware metrics remain unavailable. Existing energy/dashboard/signing settings preserved. Broker ACL and real Dell GPU collector still require verification.

## 0.2.12
Accept dedicated VISION /alien/gpu and combined GPU status, distinguish missing counters from valid zero, display source and receipt count. No new privileges or command subscriptions.
