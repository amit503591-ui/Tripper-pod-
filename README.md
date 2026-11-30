# Tripper Sync

Companion Android app for Royal Enfield motorcycle owners that syncs real-time turn-by-turn navigation, compass heading, clock themes, caller/music HUD, road speed limits, and Tripper Pod battery status over Bluetooth Low Energy (Android 8.0+ / API 26–36).

## Automated Builds with GitHub Actions

This repository includes two GitHub Actions workflows so you can automatically build, test, and download installable APKs directly from GitHub:

### 1. Continuous Integration — Debug APK (`.github/workflows/android-ci.yml`)
- **Triggers:** Every push or pull request to `main` / `master`, or manually from the **Actions** tab (**Android CI Build → Run workflow**).
- **What it does:**
  1. Sets up JDK 21, Android SDK 36.1, and Gradle 9.3.1.
  2. Decodes `debug.keystore.base64` for consistent APK signing.
  3. Runs Robolectric & JVM unit tests (`gradle :app:testDebugUnitTest`).
  4. Builds `app-debug.apk` (`gradle :app:assembleDebug`) and uploads it as the downloadable **`tripper-sync-debug-apk`** artifact.

### 2. Automated Releases — Direct APK/AAB Download Links (`.github/workflows/android-release.yml`)
- **Triggers:** Pushing a version tag (e.g. `v1.0.0`) or manually running **Android Release Build** from the **Actions** tab.
  ```bash
  git tag v1.0.0
  git push origin v1.0.0
  ```
- **What it does:**
  - Always builds, verifies, and attaches `TripperSync-<tag>-debug.apk` plus `SHA256SUMS.txt` to a **GitHub Release** (ready to download with zero secret setup).
  - If Play Store signing secrets are configured, it also builds and attaches the signed **`TripperSync-<tag>-release.apk`** and **`TripperSync-<tag>-release.aab`**.

### Optional: Configure Signed Release Builds (GitHub Secrets)
To enable signed Release APK and Play Store AAB builds, add these three secrets under **GitHub Repo → Settings → Secrets and variables → Actions**:

| Secret Name | Description |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded contents of your upload keystore (`base64 -w 0 my-upload-key.jks`), using key alias `upload`. |
| `STORE_PASSWORD` | Keystore password. |
| `KEY_PASSWORD` | Key password for the `upload` alias. |

## Core Features
- **Bluetooth LE Scanner & Auto-Reconnect:** Scans and pairs with Tripper Pods and automatically reconnects when bike ignition turns ON.
- **Tripper Pod Battery Monitor:** Displays live pod battery percentage via BLE Battery Service (`180F`/`2A19`) and custom pod telemetry frames on the Cockpit dashboard and Pod BLE screen.
- **Turn-by-Turn & External Maps Bridge:** Built-in OSRM routing with offline route caching, plus live online/offline notification bridge for Google Maps, Mappls, and Waze.
- **Compass Mode, Clock Themes & Speed Limits:** Hardware sensor direction-only compass, 4 customizable clock faces, customizable ETA modes, Night/Stealth modes, background Call/Music HUD, and live OSM road speed limits.
