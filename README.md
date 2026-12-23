# Tripper Sync

Companion Android app for Royal Enfield motorcycle owners that syncs real-time turn-by-turn navigation, compass heading, clock themes, caller/music HUD, road speed limits, and Tripper Pod battery status over Bluetooth Low Energy (Android 8.0+ / API 26–36).


## Core Features
- **Bluetooth LE Scanner & Auto-Reconnect:** Scans and pairs with Tripper Pods and automatically reconnects when bike ignition turns ON.
- **Tripper Pod Battery Monitor:** Displays live pod battery percentage via BLE Battery Service (`180F`/`2A19`) and custom pod telemetry frames on the Cockpit dashboard and Pod BLE screen.
- **Turn-by-Turn & External Maps Bridge:** Built-in OSRM routing with offline route caching, plus live online/offline notification bridge for Google Maps, Mappls, and Waze.
- **Compass Mode, Clock Themes & Speed Limits:** Hardware sensor direction-only compass, 4 customizable clock faces, customizable ETA modes, Night/Stealth modes, background Call/Music HUD, and live OSM road speed limits.

## Automated Signed APK Releases on GitHub
Every push to `main` / `master`, any `v*` tag push (e.g. `v1.2.0`), or a manual trigger of **Actions → Auto Build & Publish Signed Release** automatically runs unit tests, audits Google Play Protect compliance, builds a full-size (unminified) signed Release APK + Play Store AAB + `SHA256SUMS.txt`, and publishes them to **GitHub Releases** (detected automatically by the app's built-in updater).

### Optional: Configure Your Permanent Signing Key (Recommended for In-Place Updates)
If no secrets are set, GitHub Actions signs releases with an ephemeral key so builds still succeed. To allow seamless in-place Android upgrades across releases, generate one keystore and add 3 GitHub Actions Secrets (`Settings → Secrets and variables → Actions`):

```bash
keytool -genkeypair -v -keystore my-upload-key.jks -storetype PKCS12 \
  -alias upload -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 my-upload-key.jks   # macOS: base64 -i my-upload-key.jks | tr -d '\n'
```

- `KEYSTORE_BASE64`: Base64-encoded contents of `my-upload-key.jks` (must use alias `upload`)
- `STORE_PASSWORD`: Keystore password
- `KEY_PASSWORD`: Key password

