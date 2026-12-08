# DeviceAlert

An Android app that watches for nearby Bluetooth devices, and optionally vehicle Wi-Fi networks, and alerts you when one you care about shows up. It also shows everything around you in a live scanner list and keeps a private collection of every device it has seen.

> **Status: in active use, released through GitHub Releases** (see the version on the [latest release](https://github.com/tonyispht/DeviceAlert/releases/latest)). Core monitoring, alerts and boot resume have been confirmed on the owner's phone. Everything up to 0.27.2 has been tested on the owner's phone; the 0.28.0 features (signal analysis, radar, guard, new decoders) are marked untested on hardware in [docs/TESTING.md](docs/TESTING.md); progress notes are in [docs/PROGRESS.md](docs/PROGRESS.md).

## Features

**Watching and alerts**
- Watch list by exact address, address prefix, name (exact, contains, ignore case) or device rule (type, maker), with per-entry cooldown, sound and minimum signal. You can also watch whole categories (for example "any tracker").
- Background monitoring in a foreground service that keeps working with the app closed or the screen off, and can resume after a reboot.
- Alerts with sound (alarm stream, headphone-aware), vibration, a neon screen flash and a notification with Silence and Snooze actions. Optional unknown-tracker alert for a tracker that stays near you.
- "This is mine": a device marked as yours raises no alert unless a watch-list entry names it by address or name.

**Scanner list (Home)**
- Live list of nearby devices with a type icon, signal, maker and type guess, decoded sensor values, and Locate (signal "Geiger counter") and Ring where supported. There is a normal or single-line view, filters by category, sorting, Apple grouping, and a new-device sound.
- Hide devices by address, name (exact, starts with, contains), type or whole category.
- Teach the app what an unknown device is; an offline device database (IEEE vendors, Bluetooth SIG numbers, hand-written rules) guesses the rest.

**Safety (anti-stalking)**
- "Am I being tracked?" sweep, and a "followed me" list that remembers devices across days and scores them. Scores are guesses, never proof.
- Ring tracker tags that are away from their owner, where the tag allows it.
- Read the web link on a found tag with NFC.
- Map replay of where a device was with you.
- Optional PIN, fingerprint or face lock.

**Vehicle Wi-Fi (optional, off by default)**
- Lists nearby Wi-Fi networks that look like car hotspots, dash cams, CarPlay / Android Auto adapters and plug-in car hotspots, on a Cars screen and at the top of the Home list.
- While monitoring, vehicle networks are saved to the collection, and a car you choose to watch raises an alert when it comes back (background Wi-Fi results are slow; see Known limits).

**Clusters**
- Reads the mix of Bluetooth devices and Wi-Fi networks nearby and suggests what it is (shop, office, hacking kit, police nearby, drone flying and more), with the evidence. Guesses, never proof.

**Records**
- Collection of every device seen, with days seen, notes, favorites, stats and CSV export. There is also detection history, sensor graphs with alert rules, diagnostics and a redacted event log.
- Backup and restore in one file: watch list, names, my devices, hidden devices and hide rules, sensor rules, the collection, settings, guard places and cluster choices.

No analytics, no ads, no Google Play Services. Everything stays on the phone. The only network use is the optional update check, the optional device-rule download, and the optional street background on the map (see below).

## Permissions

Each is requested step by step from the Home checklist, with an explanation.

| Permission | Why |
|---|---|
| `BLUETOOTH_SCAN` | Scan for nearby Bluetooth LE devices. Not marked `neverForLocation`, because that flag can hide some BLE beacons. |
| `BLUETOOTH_CONNECT` | Read cached device names. Optional. |
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | Needed by Android for scanning without `neverForLocation`. Your location is only read and stored if you turn on Record on the Map screen. Location services (the system switch) must also be on. |
| `ACCESS_BACKGROUND_LOCATION` | Optional. May be needed for scanning with the screen off on some phones; not yet verified (see `docs/TESTING.md`, P3-3). |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` | Optional vehicle Wi-Fi list (Settings, off by default): read the names of nearby Wi-Fi networks and ask Android for a fresh scan. No network is joined. Android also requires precise location for Wi-Fi scan results. |
| `POST_NOTIFICATIONS` | Show the monitoring status notification. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE` | Run the scanner in the background. |
| `FOREGROUND_SERVICE_LOCATION` | Optional map: lets monitoring note positions while the app is closed, only while Record is on. |
| `USE_FULL_SCREEN_INTENT`, `SYSTEM_ALERT_WINDOW` | Optional. Let the neon red alert flash wake the screen over the lock screen and appear while the phone is in use. Granted from Settings, not at install. |
| `NFC` | Optional. Read the link on a found tracker tag, only while that screen is open. |
| `USE_BIOMETRIC` | Optional app lock: unlock with fingerprint or face. |
| `INTERNET` | Checking and downloading updates from this project's public GitHub releases over HTTPS, the optional device-rule download, and map tiles while Streets is on. Automatic checks are off by default. |
| `REQUEST_INSTALL_PACKAGES` | Lets the app hand a downloaded update to Android's installer. Android still asks you to confirm, and only accepts an APK signed with the same key. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Lets the app show the system prompt for a battery exemption. Optional; you can decline. |

## Map

Home > Map shows where devices were heard. **Record** (off by default) notes the phone's GPS position while it is scanning: monitoring on, or the app open on any page. A dot is where your phone was, not the device's exact position. Positions stay on the phone, are not part of backup files, and are removed with old collection entries or by "Delete locations".

**Streets** (off by default) draws OpenStreetMap behind the dots. It downloads the map squares you are looking at from `tile.openstreetmap.org`, which tells that server roughly what area you are viewing. Map data (c) OpenStreetMap contributors.

## Device database

The app ships an offline database (IEEE vendor ranges, Bluetooth company and service names, hand-written rules) that guesses the vendor and type of devices that do not broadcast a name. See `docs/DEVICE_DATABASE.md` and `THIRD_PARTY_NOTICES.md`. Guesses are not proof of identity.

## In-app updates

Settings > App updates checks `github.com/tonyispht/DeviceAlert` releases. The download is limited to that repository's release assets, verified against GitHub's SHA-256 digest when provided, and installed through Android's package installer after you confirm. Optional automatic check: at most once a day when the app opens. The first build with this feature must be installed manually.

## Installing

This app is distributed as a sideloaded APK; it is not on Google Play.

1. Download `DeviceAlert-<version>.apk` from the [latest release](https://github.com/tonyispht/DeviceAlert/releases/latest) on your phone.
2. Open it and allow installing from that source when Android asks.
3. Later updates: Settings > App updates in the app, or download the next release the same way. Releases are signed with the same key, so they install over each other and keep your data.

CI builds (Actions > CI > `devicealert-debug-apk`) are signed with a throwaway debug key and cannot be installed over a release; use them only for testing. See [docs/RELEASE.md](docs/RELEASE.md) for how releases are made.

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
- The vehicle Wi-Fi list (Cars screen) only sees cars whose hotspot, dash cam or wireless phone adapter is switched on, and it guesses from network names and hardware makers, which owners can change or copy. It scans about every 30 seconds while Home or Cars is on screen; in the background Android allows about one Wi-Fi scan every 30 minutes, so an alert for a watched car can come late or be missed if the car only passes by.
- Phone-maker battery restrictions can stop background scanning. See https://dontkillmyapp.com for device-specific steps.

## Troubleshooting

At runtime:

- *No detections with the screen off*: allow the battery exemption and background location from the Home checklist, and see https://dontkillmyapp.com for your phone's maker.
- *Cars screen shows nothing*: Wi-Fi (or "Wi-Fi scanning" in location settings), location services and precise location must be on; only cars whose hotspot or Wi-Fi accessory is switched on can be seen.
- *A device keeps coming back after hiding it*: it probably changes address. Hide it by name, type or category instead.

For build problems:

- *"requires libraries and applications that depend on it to compile against version 37.1 or later"*: install `platforms;android-37.2` with `sdkmanager`.
- *Gradle fails with an AGP/Gradle version message*: use `./gradlew`, not a system Gradle. AGP 9.5 needs Gradle 9.6.0 or newer.
- *"SDK location not found"*: create `local.properties` as shown above or set `ANDROID_HOME`.

## License

MIT. See [LICENSE](LICENSE).
