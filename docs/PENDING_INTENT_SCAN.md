# PendingIntent scan: evaluation as a recovery fallback

Status: evaluated on paper, **not implemented, not tested on hardware**. Decision: do not ship it as a fallback yet. Revisit if the hardware tests show the foreground service scan is lost in ways a restart cannot fix.

## What it is

`BluetoothLeScanner.startScan(filters, settings, PendingIntent)` is public API. The system delivers results as broadcasts to a component of the app, even when the scanning code is not running. It is the documented way to keep receiving matches for a long time without a live callback object. The public SDK has the same filter limits as the callback form (one-argument `setDeviceAddress` only, so public addresses).

## What it can do

- Keep scan results flowing after the app's process was killed (the system starts the process to deliver the broadcast), until the user force-stops the app.
- Run a short piece of code in a receiver for each batch of results.

## What it cannot do (or what is unverified)

- **Start a foreground service from the receiver.** Android 12+ restricts background foreground-service starts. The list of exemptions in the official page includes boot broadcasts, notification and widget interaction, exact alarms for user-requested actions, and apps the user excluded from battery optimization. It does not list Bluetooth scan result broadcasts. Without an exemption the start throws `ForegroundServiceStartNotAllowedException`. Source: https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- **Play audio.** Android 17 blocks background audio unless the app has a foreground service with while-in-use capability, with an exception for exact-alarm permission plus `USAGE_ALARM` audio. A receiver with no foreground service has neither. Source: https://developer.android.com/about/versions/17/changes/bg-audio
- **Escape throttling.** Android can still downgrade or stop long scans. Whether PendingIntent scans are treated more leniently on a given phone is unknown here.
- **Guarantee screen-off delivery without filters.** The same rule applies: use real filters.

## What it could still do as a fallback

A receiver can post a high-priority notification. A notification channel with a sound is played by the system, not by the app's audio code, so the Android 17 audio restriction should not apply. This is the "notification channel with sound" fallback from the Android 17 design in Phase 4. Whether it works is **untested**.

## Duplicate-alert rule if it is ever added

Both paths (service callback and PendingIntent receiver) must feed the same detection pipeline, with the presence tracker persisted so it survives a process restart, and alerts must be keyed by device address. Otherwise one packet could alert twice.

## Why it is not in the build now

- The tracker currently lives in memory, so a receiver in a fresh process would treat every device as new and could alert again.
- The foreground service already restarts itself with START_STICKY, and the scan is restarted by a watchdog.
- It adds a second code path that cannot be verified without hardware.

## Hardware test to decide (Phase 3 test P3-9 in TESTING.md)

Observe, after a long idle and after removing the app from Recents, whether the service scan is still delivering results. If it is, nothing more is needed.
