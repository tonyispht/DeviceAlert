# Android 17 background audio

Status: design based on Android 17 documentation as read during the build. **None of this has been verified on a device.** See TESTING.md P4-7 and P4-10 to P4-13.

## The problem

Android 17 restricts apps from playing audio while in the background. An app generally needs a foreground service started while the user could see the app (a "while-in-use" start) to play audio. Failures are silent: no exception is thrown, and an audio focus request returns FAILED. A foreground service started from boot does not get the while-in-use capability.

The documented exception is for alarm-style apps that hold the exact alarm permission and use `USAGE_ALARM`.

## What DeviceAlert does

1. Declares `USE_EXACT_ALARM` (granted automatically, cannot be revoked by the user). This is intended to qualify the app for the alarm exception. **Whether it actually qualifies is unverified.** Google Play restricts this permission to alarm and calendar apps, but DeviceAlert is sideloaded.
2. Plays alerts with `USAGE_ALARM` and requests audio focus first.
3. If the focus request fails, the alert is treated as blocked and the notification channel sound is used instead (channel `alerts_sound`). Otherwise a silent heads-up channel (`alerts`) is used so there is never a double sound.
4. Settings has Test alert, which reports played, blocked or failed.

## Testing without waiting for a real device

```
adb shell cmd audio set-enable-hardening enable
adb shell cmd audio set-enable-hardening disable
adb shell cmd audio set-enable-hardening throw
```

## Known unknowns

- Whether USE_EXACT_ALARM qualifies the app after a reboot before the user opens it.
- The notification-channel fallback always plays the built-in default sound (a channel's sound is fixed). With headphones connected the fallback is skipped so nothing comes out of the speaker.
- Do Not Disturb behaviour for the alarm usage.
