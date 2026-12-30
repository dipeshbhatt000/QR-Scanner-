# QR Scanner
Open this folder in Android Studio (Ladybug or newer, JDK 17), let Gradle sync, then Run on a real device.
The Gradle wrapper is not included; use Gradle 8.9+ if building from a terminal (`gradle assembleDebug`).

Notes
- Wi-Fi: Connect uses WifiNetworkSuggestion (Android 10+). WEP and enterprise networks are copy-only.
  Suggestions are removed if the app is uninstalled.
- Permissions: CAMERA, plus CHANGE_WIFI_STATE (no prompt), which suggestions require.
- History (latest 200) is stored unencrypted in app-private DataStore, including Wi-Fi passwords. Backup is off.
