# DeviceAlert

An Android app that watches in the background for Bluetooth devices on a list you define. When one is detected it sounds an alert and shows which device it was.

> **Status: early development (Phase 1 of 6, skeleton).** The current build only shows a placeholder screen. Scanning, the watch list and alerts are not implemented yet. Nothing here has been tested on a phone. See [docs/PROGRESS.md](docs/PROGRESS.md).

## Planned features

- Watch list of devices matched by MAC address or name, with per-entry cooldown, alert sound and minimum signal strength.
- Background monitoring through a foreground service that keeps working with the app closed or the screen off.
- Alert with sound, vibration and a notification showing the label, advertised name, address, signal strength and time. Silence and snooze actions.
- "Scan nearby" screen to add a device with one tap.
- Detection history, diagnostics and a redacted log export.
- Optional resume after reboot and optional Classic Bluetooth discovery.

No internet permission, no analytics, no ads, no Google Play Services.

## Permissions

The Phase 1 build declares **no permissions**. Planned for later phases, each requested step by step with an explanation:

| Permission | Why |
|---|---|
| `BLUETOOTH_SCAN` | Scan for nearby Bluetooth LE devices. |
| `BLUETOOTH_CONNECT` | Read cached device names and Bluetooth state. |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | Needed by Android for scanning without the `neverForLocation` flag, which can hide some beacons. Background location needs are still being researched. |
| `POST_NOTIFICATIONS` | Show the monitoring and alert notifications. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE` | Run the scanner in the background. |
| `VIBRATE` | Vibrate on alert. |
| `RECEIVE_BOOT_COMPLETED` | Optional resume after reboot. |
| Exact alarm permission | Android 17 background audio rules (choice between `SCHEDULE_EXACT_ALARM` and `USE_EXACT_ALARM` still to be decided and explained). |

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
- Bluetooth LE scanning does not find every Bluetooth device. Classic discovery is optional and limited.
- Name matching with "contains" or ignore-case may not work with the screen off.
- Detection can be delayed or missed. Signal strength (RSSI) is not an accurate distance. **Do not use this as a safety-critical alarm.**
- Force stop ends monitoring until you open the app again.
- Phone-maker battery restrictions can stop background scanning. See https://dontkillmyapp.com for device-specific steps.

## Troubleshooting

Nothing to troubleshoot at runtime yet. For build problems:

- *"requires libraries and applications that depend on it to compile against version 37.1 or later"*: install `platforms;android-37.2` with `sdkmanager`.
- *Gradle fails with an AGP/Gradle version message*: use `./gradlew`, not a system Gradle. AGP 9.5 needs Gradle 9.6.0 or newer.
- *"SDK location not found"*: create `local.properties` as shown above or set `ANDROID_HOME`.

## License

MIT. See [LICENSE](LICENSE).
