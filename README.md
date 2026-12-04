# DeviceAlert

An Android app that watches in the background for Bluetooth devices on a list you define. When one is detected it sounds an alert and shows which device it was.

> **Status: early development (Phase 3 of 6).** You can manage the watch list, scan nearby, and start background monitoring that shows detected devices on the Home screen. Sound and notification alerts are not implemented yet. **Bluetooth behavior has not been tested on a phone.** See [docs/PROGRESS.md](docs/PROGRESS.md).

## Planned features

- Watch list of devices matched by MAC address or name, with per-entry cooldown, alert sound and minimum signal strength.
- Background monitoring through a foreground service that keeps working with the app closed or the screen off.
- Alert with sound, vibration and a notification showing the label, advertised name, address, signal strength and time. Silence and snooze actions.
- "Scan nearby" screen to add a device with one tap.
- Detection history, diagnostics and a redacted log export.
- Optional resume after reboot and optional Classic Bluetooth discovery.

No analytics, no ads, no Google Play Services. The only network use is the optional in-app update check (see below).

## Permissions

Each is requested step by step from the Home checklist, with an explanation.

| Permission | Why |
|---|---|
| `BLUETOOTH_SCAN` | Scan for nearby Bluetooth LE devices. Not marked `neverForLocation`, because that flag can hide some BLE beacons. |
| `BLUETOOTH_CONNECT` | Read cached device names. Optional. |
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | Needed by Android for scanning without `neverForLocation`. The app does not read or store your location. Location services (the system switch) must also be on. |
| `ACCESS_BACKGROUND_LOCATION` | Optional. May be needed for scanning with the screen off on some phones; not yet verified (see `docs/TESTING.md`, P3-3). |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` | Optional vehicle Wi-Fi list (Settings, off by default): read the names of nearby Wi-Fi networks and ask Android for a fresh scan. No network is joined. Android also requires precise location for Wi-Fi scan results. |
| `POST_NOTIFICATIONS` | Show the monitoring status notification. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE` | Run the scanner in the background. |
| `USE_FULL_SCREEN_INTENT`, `SYSTEM_ALERT_WINDOW` | Optional. Let the neon red alert flash wake the screen over the lock screen and appear while the phone is in use. Granted from Settings, not at install. |
| `INTERNET` | Only for checking and downloading updates from this project's public GitHub releases over HTTPS. Nothing about you or your devices is sent. Automatic checks are off by default. |
| `REQUEST_INSTALL_PACKAGES` | Lets the app hand a downloaded update to Android's installer. Android still asks you to confirm, and only accepts an APK signed with the same key. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Lets the app show the system prompt for a battery exemption. Optional; you can decline. |

## Device database

The app ships an offline database (IEEE vendor ranges, Bluetooth company and service names, hand-written rules) that guesses the vendor and type of devices that do not broadcast a name. See `docs/DEVICE_DATABASE.md` and `THIRD_PARTY_NOTICES.md`. Guesses are not proof of identity.

## In-app updates

Settings > App updates checks `github.com/tonyispht/DeviceAlert` releases. The download is limited to that repository's release assets, verified against GitHub's SHA-256 digest when provided, and installed through Android's package installer after you confirm. Optional automatic check: at most once a day when the app opens. The first build with this feature must be installed manually.

## Installing

This app is distributed as a sideloaded APK; it is not on Google Play.

1. Open the repository's **Actions** tab, pick the latest successful **CI** run and download the `devicealert-debug-apk` artifact (a zip containing `app-debug.apk`). GitHub requires you to be signed in to download artifacts.
2. Unzip it and copy `app-debug.apk` to your phone.
3. Open the file on the phone and allow installing from that source when Android asks.

**Signing note:** CI debug builds are signed with a debug key that is generated on the build machine and can differ between runs. Android will refuse to install a build over one signed with a different key. Uninstall the old build first (this deletes the app's data). A release build with a stable key, stored in GitHub Secrets, will be set up before the first release.

## Building

Requirements: JDK 17, Android SDK with platform `android-37.2` and build-tools `36.0.0`. Gradle is pinned by the wrapper (9.6.0).

```
echo "sdk.dir=/path/to/Android/Sdk" > local.properties   # not committed
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. CI runs the same steps (`.github/workflows/ci.yml`).

## Known limits

These apply to the finished app and will also be shown in it.

- Many phones, watches and privacy-focused devices rotate their MAC address, so a saved MAC may stop matching.
- Names can be missing, change, be shared or be spoofed. A match does not prove a device's identity.
- A device that is not advertising or discoverable may not be detected, including some devices already connected to another device.
- Bluetooth LE scanning does not find every Bluetooth device. Optional Classic discovery (Settings, off by default) finds more but only devices that are discoverable, uses more battery and may not work with the screen off.
- Name matching with "contains" or ignore-case, and address prefix matching, may not work with the screen off.
- On Android 17, background alert sound depends on an exception for alarm apps that is unverified; if Android blocks it the app falls back to the notification sound, or to no sound when headphones are connected.
- Resuming after a reboot may be refused by Android; the app then shows a notification to open it.
- Detection can be delayed or missed. Signal strength (RSSI) is not an accurate distance. **Do not use this as a safety-critical alarm.**
- Force stop ends monitoring until you open the app again.
- The vehicle Wi-Fi list (Cars screen) only sees cars whose hotspot, dash cam or wireless phone adapter is switched on, and it guesses from network names and hardware makers, which owners can change or copy. It scans only while the Cars screen is open.
- Phone-maker battery restrictions can stop background scanning. See https://dontkillmyapp.com for device-specific steps.

## Troubleshooting

Nothing to troubleshoot at runtime yet. For build problems:

- *"requires libraries and applications that depend on it to compile against version 37.1 or later"*: install `platforms;android-37.2` with `sdkmanager`.
- *Gradle fails with an AGP/Gradle version message*: use `./gradlew`, not a system Gradle. AGP 9.5 needs Gradle 9.6.0 or newer.
- *"SDK location not found"*: create `local.properties` as shown above or set `ANDROID_HOME`.

## License

MIT. See [LICENSE](LICENSE).
