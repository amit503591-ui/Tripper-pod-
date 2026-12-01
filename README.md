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

### Configure Signed Release APK & Play Store AAB (GitHub Secrets)
To generate a privately signed **Release APK** (`app-release.apk`) and **Google Play App Bundle** (`app-release.aab`):

1. **Generate your private upload keystore** (run once on your computer):
   ```bash
   keytool -genkeypair -v \
     -keystore my-upload-key.jks \
     -alias upload \
     -keyalg RSA -keysize 2048 -validity 10000
   ```
2. **Base64-encode the keystore:**
   - Linux/macOS: `base64 -w 0 my-upload-key.jks` (on macOS: `base64 -i my-upload-key.jks | tr -d '\n'`)
   - Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("my-upload-key.jks"))`
3. **Add these three secrets** under **GitHub Repo → Settings → Secrets and variables → Actions**:

| Secret Name | Description |
| --- | --- |
| `KEYSTORE_BASE64` | Base64 string from Step 2 (keep `my-upload-key.jks` private—never commit it). |
| `STORE_PASSWORD` | Keystore password you chose in Step 1. |
| `KEY_PASSWORD` | Key password for the `upload` alias. |

4. **Trigger a release:** Push a tag (`git tag v1.0.0 && git push origin v1.0.0`) or run **Actions → Android Release Build → Run workflow** to get verified `TripperSync-<tag>-release.apk` and `TripperSync-<tag>-release.aab` files.

### Google Play Protect & Android 13+ Installation Notes
Because Tripper Sync includes **Notification Access** (`BIND_NOTIFICATION_LISTENER_SERVICE`) to mirror Google Maps/Mappls/Waze turns and show incoming caller names, Android's Play Protect Enhanced Fraud Protection may block direct browser/file-manager sideloading:
- **Zero-warning install (recommended):** Upload `TripperSync-<tag>-release.aab` to **Google Play Console → Internal Testing** and install via the Play Store link.
- **Direct personal device install:** Install via USB (`adb install TripperSync-v1.0.0-release.apk`), or tap **More details → Install anyway** if offered.
- **Android 13+ Restricted Settings:** After sideloading, if the **Notification Access** toggle is greyed out, open **Settings → Apps → Tripper Sync → ⋮ (top-right) → Allow restricted settings**, then re-enable the Notification Bridge inside the **Pod BLE** tab.

## Core Features
- **Bluetooth LE Scanner & Auto-Reconnect:** Scans and pairs with Tripper Pods and automatically reconnects when bike ignition turns ON.
- **Tripper Pod Battery Monitor:** Displays live pod battery percentage via BLE Battery Service (`180F`/`2A19`) and custom pod telemetry frames on the Cockpit dashboard and Pod BLE screen.
- **Turn-by-Turn & External Maps Bridge:** Built-in OSRM routing with offline route caching, plus live online/offline notification bridge for Google Maps, Mappls, and Waze.
- **Compass Mode, Clock Themes & Speed Limits:** Hardware sensor direction-only compass, 4 customizable clock faces, customizable ETA modes, Night/Stealth modes, background Call/Music HUD, and live OSM road speed limits.
