# Tripper Sync

Companion Android app for Royal Enfield motorcycle owners that syncs real-time turn-by-turn navigation, compass heading, clock themes, caller/music HUD, road speed limits, and Tripper Pod battery status over Bluetooth Low Energy (Android 8.0+ / API 26–36).


## Core Features
- **Bluetooth LE Scanner & Auto-Reconnect:** Scans and pairs with Tripper Pods and automatically reconnects when bike ignition turns ON.
- **Tripper Pod Battery Monitor:** Displays live pod battery percentage via BLE Battery Service (`180F`/`2A19`) and custom pod telemetry frames on the Cockpit dashboard and Pod BLE screen.
- **Turn-by-Turn & External Maps Bridge:** Built-in OSRM routing with offline route caching, plus live online/offline notification bridge for Google Maps, Mappls, and Waze.
- **Compass Mode, Clock Themes & Speed Limits:** Hardware sensor direction-only compass, 4 customizable clock faces, customizable ETA modes, Night/Stealth modes, background Call/Music HUD, and live OSM road speed limits.
