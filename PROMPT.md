# DeviceAlert: Build Prompt

You are building **DeviceAlert**, an Android app that watches in the background for Bluetooth devices on a user-defined list. When one is detected, it sounds an alert and shows which device it was.

**Repository:** https://github.com/tonyispht/DeviceAlert (empty when this prompt was written; check its current state first). You have GitHub access to commit and push.

## How to work

- Build in the phases listed at the end. Finish, commit and report on one phase before starting the next.
- At the start of a session, read this file, `docs/PROGRESS.md` and the existing code. Continue from there and don't rewrite working code.
- Android rules and library versions change. Check official documentation for current stable versions of Android Gradle Plugin, Gradle, Kotlin, Compose and the SDK, and check the APIs named here. If the docs disagree with this prompt, follow the docs and tell me.
- Write complete files. No placeholders, stubs presented as finished, or "rest unchanged" comments.
- Never say something builds, passes or works unless you saw it happen. Label everything else "untested".
- This repo may be public. Never commit keystores, tokens, real MAC addresses, real device names or personal data. Use fake examples such as `AA:BB:CC:DD:EE:FF`.
- Don't force-push or delete existing work without asking.

## Tech choices

- Kotlin, Jetpack Compose, Material 3, Coroutines and Flow
- Single app module, MVVM, manual dependency injection
- Room for the watch list and detection history; DataStore for settings
- `minSdk 31`; compile and target the latest stable SDK (API 37 or newer)
- Package: `io.github.tonyispht.devicealert`
- No internet permission, analytics, ads or Google Play Services
- Must work on stock Android and AOSP-based ROMs without root. Distribution is a sideloaded APK from GitHub.

## Features

### Watch list
- Add, edit, delete, enable and disable entries.
- Each entry has a user label, match type (MAC or name), match value, cooldown, alert sound and optional minimum RSSI.
- MAC: validate, normalize to uppercase with colons, and reject duplicates.
- Name: exact, case-sensitive match by default. Offer "contains" and ignore-case as options marked **"may not work with screen off"**.
- A "Scan nearby" screen shows name, address and RSSI, so the user can tap a device to add it.

### Monitoring
- Clear Start and Stop control, with state that reflects the real service and scanner.
- A foreground service of type `connectedDevice` with an ongoing notification showing status, entry count, last detection and a Stop action.
- Keeps working with the app closed from the foreground, removed from Recents, or the screen off.
- Optional "resume after reboot", only if monitoring was on before.

### Alerts
- On a match, play a sound, vibrate and post a high-priority notification showing the label, advertised name (or "unnamed"), address, RSSI and time.
- Tapping the notification opens the detection details. It includes **Silence** and **Snooze this device** actions.
- Do not depend on launching an Activity from the background or on full-screen intents.
- Use `AudioAttributes.USAGE_ALARM`. Let the user pick a system or custom sound (persist URI access), set the duration (default 10 seconds) and test it. Fall back to the default alarm sound. Don't silently change system volume; warn if alarm volume is zero. Explain any Do Not Disturb limits.
- Alert when a device first appears. Alert again only after it has been unseen for the "gone" period (default 60 seconds) **and** its cooldown (default 5 minutes) has passed. Scan restarts and repeated packets must not retrigger.
- If several devices match at once, list each one without overlapping sounds.
- Keep a clearable detection history, capped by size or age.

## Bluetooth rules that affect reliability

Treat these as design requirements.

**Filtered scanning**
- Unfiltered scans stop when the screen is off, and an empty `ScanFilter` is not a reliable workaround.
- Build one real filter per enabled exact-match entry (`setDeviceName` or `setDeviceAddress`). Rebuild when the list changes. Never start an unfiltered background scan when the list is empty.
- For MAC entries, note that one-argument `setDeviceAddress` assumes a public address, so it may miss a random one. Check which address-type options the current **public** SDK offers, and don't use hidden or privileged APIs. If random addresses can't be filtered, explain the limit, use screen-on software matching and add a hardware test.
- "Contains" and ignore-case matching need software matching on a broader scan. Do this only while the screen is on, and say so in the UI.
- Match results again in code. Check both the scan record name and the cached device name when available.
- Filters can have hardware limits. Handle large lists and show a clear error or limit.

**Keeping the scan alive**
- Android can downgrade long-running scans without telling the app. The timeout varies by device and can be as short as 5 minutes. Restart the scan about every 4 minutes.
- Send **every** scan start through one rate limiter: no more than 4 starts in any rolling 30 seconds (the observed system limit is 5). Rejection may be silent. Debounce watch list edits.
- Add a watchdog for failed or stopped scanning. No results can simply mean no listed devices are nearby, so don't report silence as a failure.
- Handle `onScanFailed` with backoff, Bluetooth off and on, revoked permissions and process restart (`START_STICKY`, restoring state from storage). The service must restart scanning without needing the UI.
- Make the scan mode selectable: Low latency, Balanced (default) or Low power. Explain the battery and detection-speed tradeoff.
- Evaluate a `PendingIntent` scan as a recovery fallback. Document what it can and cannot do under current background-start rules. It must not create duplicate alerts.

**Permissions**
- Declare and request what the target SDK requires: `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `VIBRATE`, `RECEIVE_BOOT_COMPLETED`, and fine and coarse location.
- Do **not** set `neverForLocation`: it can filter out some BLE beacons. Check what location access the service then needs with the screen off and after reboot, including `ACCESS_BACKGROUND_LOCATION` and whether Location services must be on. Request permissions step by step, with a plain explanation for each.
- Offer a battery optimization exemption with an explanation, and link to help for manufacturer or ROM battery restrictions.
- Start monitoring from a visible user action. Handle denied permissions without crashing.

**Android 17 background audio**
- Apps targeting API 37 that play audio in the background need a foreground service with while-in-use capability. A service started while the app is visible gets it. One started from boot generally does not.
- The documented exception requires the exact alarm permission **and** `USAGE_ALARM` audio. Blocked playback can fail silently.
- Read https://developer.android.com/about/versions/17/changes/bg-audio and design for both user start and reboot. Compare `SCHEDULE_EXACT_ALARM` with `USE_EXACT_ALARM`, and explain your choice.
- If the permission is missing after reboot, don't claim alarms are ready. Use a notification channel with sound as a fallback if testing confirms it works, or ask the user to tap to re-arm. Prevent double sounds.
- Don't add the `mediaPlayback` service type without checking boot-start restrictions.

**Classic Bluetooth**
- BLE scanning does not find every Bluetooth device.
- After BLE works, add an **off-by-default** "Classic discovery" mode using `startDiscovery()`. It only finds discoverable devices, uses more power, can disrupt Bluetooth connections, and may be unreliable in the background. Verify this on hardware, schedule it conservatively and show these limits in the UI.

**Limits to state in the app and README**
- Many phones, watches and privacy-focused devices rotate their MAC addresses, so a saved MAC may stop matching.
- Names can be missing, change, be shared or be spoofed. A match does not prove identity.
- A device that isn't advertising or discoverable may not be detected, including some already connected to another device.
- Detection can be delayed or missed. RSSI is not an accurate distance. Don't present this as a safety-critical alarm.
- Force stop ends monitoring until the user opens the app again.

## Screens

1. **Home:** Start/Stop, readiness checklist with a fix button for each problem, currently detected devices and last detection
2. **Watch list:** list and add/edit form
3. **Scan nearby**
4. **History** and detection details
5. **Settings:** sound, duration, vibration, scan mode, timing, boot resume, Classic discovery and diagnostics

Diagnostics show service state, scanner state, last scan start, last result, restart count and last error. Allow the user to export a log with names and addresses redacted. Support dark theme and accessibility labels.

## Code structure and tests

- Separate UI, data, service, scanner and alert code.
- Put matching, MAC normalization, presence and cooldown logic, and scan rate limiting in plain Kotlin classes with an injectable clock.
- Unit test those classes, including boundary times, scan restarts, duplicate packets and multiple matching entries. If one device matches both a MAC and a name entry, alert once.

## Build and delivery

- If the repo is still empty, first create the default branch with an initial commit containing `README.md`. Commit this prompt as `PROMPT.md`.
- Add `.gitignore`, `docs/PROGRESS.md`, `docs/TESTING.md` and a README covering features, permissions, installation, building, limits and troubleshooting. Ask me which license to use.
- Add a GitHub Actions workflow that runs unit tests and lint, builds a debug APK and uploads it as an artifact. Pin tool versions.
- Generate a real Gradle wrapper if your tools support it. Never create a fake or corrupted wrapper JAR through a text-only API. If you can't commit it, have CI install a pinned Gradle version and document this.
- If you can't build locally, use Actions. If you can't read its results, ask me to paste the log. Fix failures before continuing.
- If GitHub refuses to let you write workflow files, give me the file and exact steps to add it.
- CI debug builds may use different signing keys, which prevents installing one over another. Document this. Before a release, propose signing through GitHub Secrets.

## Phases and completion checks

1. **Skeleton:** project, CI, docs and basic screen. *Done when CI produces an APK.*
2. **Core logic:** storage, watch list UI, matching, presence and rate limiter. *Done when tests pass.*
3. **Scanning:** permissions, Scan nearby, foreground service, filters and recovery. *Done when CI passes and a hardware test checklist is ready.*
4. **Alerts:** sound, notifications, actions, history and Android 17 handling.
5. **Reliability:** boot resume, battery guidance, diagnostics and optional Classic discovery.
6. **Release:** accessibility, final docs and known limits. Publish a release only after I approve it.

You can't test Bluetooth on my phone. In `docs/TESTING.md`, give me numbered tests with expected results for: app open; closed from Recents; screen off for 1, 15 and 60 minutes; idle overnight; reboot; Bluetooth off/on; revoked permission; device leaving and returning; two devices at once; name and MAC matching; silent and Do Not Disturb modes; and force stop. For screen-off tests, bring the listed device into range **after** the waiting period so it triggers a new detection. Include useful `adb` commands. Record each result as Pass, Fail or Not tested.

After each phase, report what changed, the commit, CI status, what remains untested and what you need from me. For phases 3 to 5, wait for my hardware results before calling the phase complete.

**Start now:** inspect the repo, briefly state your plan and any conflicts with current Android documentation, then complete Phase 1.
