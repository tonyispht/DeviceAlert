# Hardware test plan

These tests need a real phone and real Bluetooth devices. None have been run. Every result starts as **Not tested**. Record Pass, Fail or Not tested for each, with the app version and Android version.

This plan covers the finished app. Tests that depend on a phase that is not built yet will fail or not apply until that phase ships (see `docs/PROGRESS.md`).

## Setup

- Phone model / ROM / Android version: ________
- App version (Settings > Diagnostics): ________
- Test device A (BLE, advertises a name): label it "Test A" in the watch list. Use a device you own.
- Test device B (second BLE device): label "Test B".
- Add Test A by **MAC** and Test B by **name** unless a test says otherwise. Use "Scan nearby" to add them.
- Set alarm volume above zero. Disable Do Not Disturb unless the test says otherwise.
- Grant all permissions and the battery optimization exemption unless the test says otherwise.

## Useful adb commands

Enable USB debugging, connect, then (replace `io.github.tonyispht.devicealert` only if the package changes):

```
adb devices
adb logcat -s DeviceAlert                                   # app log tag (planned)
adb shell dumpsys activity services io.github.tonyispht.devicealert
adb shell dumpsys bluetooth_manager | grep -i -A5 scan      # active scans (output varies by ROM)
adb shell dumpsys power | grep -i -E "Display Power|mWakefulness"
adb shell dumpsys deviceidle whitelist | grep devicealert   # battery exemption
adb shell cmd appops get io.github.tonyispht.devicealert
adb shell dumpsys notification --noredact | grep -i devicealert
adb shell am force-stop io.github.tonyispht.devicealert     # test 21
adb shell svc bluetooth disable ; adb shell svc bluetooth enable   # tests 15-16
adb shell pm revoke io.github.tonyispht.devicealert android.permission.BLUETOOTH_SCAN
adb shell pm grant  io.github.tonyispht.devicealert android.permission.BLUETOOTH_SCAN
adb shell input keyevent KEYCODE_POWER                      # toggle screen
adb shell settings get global zen_mode                      # Do Not Disturb state
adb reboot
```

Always bring the test device into range **after** any waiting period, so it triggers a new detection. Before each test, make sure the device has been out of range for longer than the "gone" period (default 60 s) and cooldown (default 5 min).

## Tests

| # | Test | Steps | Expected | Result |
|---|---|---|---|---|
| 1 | App open, MAC match | Start monitoring with app visible. Bring Test A into range. | Alert sound plays for about 10 s, vibration, high-priority notification with label, name, address, RSSI, time. Home shows Test A as detected. Detection appears in History. | Not tested |
| 2 | App open, name match | Same as 1 with Test B (name entry). | Same as 1. | Not tested |
| 3 | Closed from Recents | Start monitoring. Swipe the app out of Recents. Wait 2 min. Bring Test A into range. | Ongoing notification stays. Alert fires. Tapping the notification opens detection details. | Not tested |
| 4 | Screen off 1 min | Start monitoring, turn the screen off, wait 1 min, bring Test A into range. | Alert fires within a few seconds to tens of seconds. | Not tested |
| 5 | Screen off 15 min | As 4 but wait 15 min. | Alert fires. Diagnostics shows scan restarts about every 4 min and a restart count that increased. | Not tested |
| 6 | Screen off 60 min | As 4 but wait 60 min. | Alert fires. No unbounded restart count, no rate-limit errors in Diagnostics. | Not tested |
| 7 | Idle overnight | Start monitoring, leave the phone idle (screen off, unplugged) about 8 h. Then bring Test A into range. Note battery drop. | Service still running, alert fires. Record battery percent used. | Not tested |
| 8 | Reboot with resume on | Enable "Resume after reboot", start monitoring, reboot, unlock once if the ROM requires, wait 2 min, bring Test A into range. | Service restarts without opening the app. Alert fires, or the app clearly shows what must be re-armed (see 9). | Not tested |
| 9 | Reboot, Android 17 audio | Same as 8. Check whether alarm sound plays. | Either sound plays, or a notification asks the user to tap to re-arm and the Home readiness checklist says alarms are not ready. Never a silent failure with "ready" shown. No double sound. | Not tested |
| 10 | Reboot with resume off | Disable resume, start monitoring, reboot. | Monitoring stays stopped. No service notification. | Not tested |
| 11 | Reboot after Stop | Start, then Stop monitoring, reboot with resume on. | Monitoring stays stopped (resume only if it was on before). | Not tested |
| 12 | Device leaving and returning (short) | Alert once. Take Test A out of range and back within 30 s. | No second alert (gone period not elapsed). | Not tested |
| 13 | Device leaving and returning (long) | Alert once. Take Test A out of range for more than 6 min, then back. | Second alert fires (gone period and cooldown elapsed). | Not tested |
| 14 | Device gone but cooldown not elapsed | Set cooldown to 10 min. Alert, leave for 2 min, return. | No alert until the cooldown has passed. | Not tested |
| 15 | Bluetooth off then on | While monitoring, turn Bluetooth off for 1 min, then on. Bring Test A into range. | Home shows Bluetooth off while off. Scanning resumes automatically after it comes on. Alert fires. Notification status reflects both states. | Not tested |
| 16 | Bluetooth toggled rapidly | Toggle Bluetooth off/on 5 times quickly. | No crash. Scanning recovers. No rate-limit errors persist. | Not tested |
| 17 | Revoked permission | While monitoring, revoke `BLUETOOTH_SCAN` (adb or Settings). | No crash. Monitoring stops or pauses and says why. Readiness checklist shows the fix button. After re-granting, monitoring can be restarted. | Not tested |
| 18 | Notification permission denied | Revoke notifications, start monitoring. | App explains the limit. Foreground service behavior matches the explanation. No crash. | Not tested |
| 19 | Two devices at once | Bring Test A and Test B into range together. | Both listed in Home and History. Sounds do not overlap. One notification per device. | Not tested |
| 20 | Device matching both MAC and name | Add Test A twice (one MAC entry, one name entry). Trigger detection. | One alert only. | Not tested |
| 21 | Force stop | `adb shell am force-stop ...` while monitoring. Bring Test A into range. | No alert and no notification (expected Android behavior). After opening the app, Home shows monitoring stopped. | Not tested |
| 22 | Name matching: exact | Entry with the exact advertised name, correct case. Then wrong case. | Matches with correct case. No match with wrong case. | Not tested |
| 23 | Name matching: contains / ignore case, screen on | Enable "contains" for a partial name. Keep the screen on. | Matches. UI shows the "may not work with screen off" warning. | Not tested |
| 24 | Name matching: contains, screen off | As 23 but turn the screen off first. | May not alert. Record the result. The UI must have said this might happen. | Not tested |
| 25 | MAC matching, public address | Add a device with a public address by MAC. Screen off. | Alert fires. | Not tested |
| 26 | MAC matching, random address | Add a device that uses a random address by MAC (for example a phone or watch). Screen on, then off. | Record which works. Limits must match what the UI says. | Not tested |
| 27 | Minimum RSSI | Set a strict minimum RSSI. Test at a distance. | No alert below the threshold, alert above it. | Not tested |
| 28 | Silent mode | Set the phone to silent/vibrate. Trigger detection. | Alarm still plays (alarm stream) at alarm volume. Vibration occurs. | Not tested |
| 29 | Alarm volume zero | Set alarm volume to zero. | App warns before and at alert time. No change to system volume. | Not tested |
| 30 | Do Not Disturb (priority only, alarms allowed) | Enable DND with alarms allowed. | Alarm plays. | Not tested |
| 31 | Do Not Disturb (total silence / alarms off) | Enable DND with alarms blocked. | Alarm is silenced as Android specifies. The app explained this limit beforehand. | Not tested |
| 32 | Silence action | Trigger an alert. Tap Silence in the notification. | Sound stops. Detection stays in History. | Not tested |
| 33 | Snooze this device | Trigger an alert. Tap Snooze this device. | No further alerts for that device for the snooze time; other devices still alert. | Not tested |
| 34 | Custom sound | Pick a custom sound file, restart the app and the phone. Trigger detection. | Custom sound plays; if the file is unavailable, default alarm sound plays. | Not tested |
| 35 | Stop action in notification | Tap Stop in the ongoing notification. | Service ends, notification disappears, Home shows Stopped. | Not tested |
| 36 | Empty watch list | Disable or delete all entries and press Start. | App refuses or explains. No unfiltered scan runs (check `dumpsys bluetooth_manager`). | Not tested |
| 37 | Watch list edit while monitoring | Add and remove entries quickly several times. | Scanning updates without errors or rate-limit failures. | Not tested |
| 38 | Classic discovery (optional) | Enable Classic discovery, make a classic Bluetooth device discoverable. | Detected only while discoverable. Power and connection-disruption warnings shown. Record background behavior. | Not tested |
| 39 | Battery optimization | Check scanning with and without the battery exemption. | Record whether alerts are delayed without it. Help link for the ROM is present. | Not tested |
| 40 | Dark theme and TalkBack | Enable dark theme and TalkBack. Walk through every screen. | Readable colors. Every control has a spoken label. | Not tested |


## Phase 3 tests (scanning, service, permissions)

Run these first. They need the Phase 3 APK. Alerts (sound, notifications for detections, History) do **not** exist yet in this build: "detected" means the device appears under **Detected now** and **Last detection** on the Home screen, and in Diagnostics (Settings > Diagnostics).

Tests 1-7, 12-20, 21-27, 35-37 and 39-40 below apply, reading "alert" as "Home shows the detection". Tests 8-11 (reboot) and 28-34, 38 (sound, snooze, Classic discovery) are for later phases.

| # | Test | Steps | Expected | Result |
|---|---|---|---|---|
| P3-1 | Permission flow | Fresh install. On Home, tap Fix on each item in order. | Each Fix shows only its own explanation and system prompt. Denying a permission opens app settings. No crash. Start stays disabled until required items are OK. | Not tested |
| P3-2 | Location services off | Turn the Location switch off, start monitoring (if possible), bring Test A near. Then turn it on. | Home shows Location services off as required. After turning it on, scanning works. **Record whether scanning also works with it off.** | Not tested |
| P3-3 | Background location, screen off | Without "Allow all the time", run test 5 (screen off 15 min). Then grant "Allow all the time" and repeat. | Record whether screen-off detection works without it. If it only works with it, tell me; the checklist wording will change. | Not tested |
| P3-4 | MAC filter: public address | Add a device you know uses a public address by MAC. Screen off, bring it in range. | Detected. | Not tested |
| P3-5 | MAC filter: random address | Add a phone or watch by MAC (it likely uses a random address). Screen on, then screen off. | Record both results. Expected from the design: found with screen on (broad scan), possibly missed with screen off. | Not tested |
| P3-6 | Name filter, screen off | Add Test B by exact name. Screen off 5 min, bring it in range. | Detected. | Not tested |
| P3-7 | Scan restarts | Monitor 30 min screen on, then Diagnostics. | Restart count is about 7 (one per 4 min). No "Scanning too frequently" errors. Detection still works after the restarts. | Not tested |
| P3-8 | Rapid watch list edits | While monitoring, toggle several entries quickly. | Scan restarts at most a few times. No crash. Last error stays empty or shows only a rate-limit message that recovers. | Not tested |
| P3-9 | Service survives idle and Recents | Remove the app from Recents, idle 1 h screen off, bring the device in range, reopen the app. | Detected device shows in Last detection. Notification still present throughout. | Not tested |
| P3-10 | Hardware filter limit | Add 10+ exact name entries, enable all, screen off. | Either works, or Diagnostics shows "Out of hardware filter resources" and Home shows the "Too many filters" status. With screen on, scanning continues via the broad fallback. Record the count where it failed. | Not tested |
| P3-11 | Scan nearby | Open Scan nearby with the screen on. | Devices appear with name, address and signal. Tapping one offers Add by address / Add by name and opens the prefilled form. Leaving the screen stops the scan. | Not tested |
| P3-12 | Notification permission denied | Deny notifications, start monitoring. | Monitoring runs. Home explains notifications are recommended. | Not tested |
| P3-13 | Android 12 vs 13+ | If you can, test the notification Fix button on Android 12. | It opens notification settings (no runtime prompt exists there). | Not tested |
| P3-14 | Reopen after force stop | Force stop, reopen the app. | Home says monitoring was on but is not running and offers Start. | Not tested |
| P4-1 | Alert while app closed | Monitoring on, app removed from Recents, screen off. Bring Test A in range. | Heads-up notification appears with device label, name, address, signal. Sound plays. Vibration if enabled. | Not tested |
| P4-2 | Alert while screen on, other app in front | Use another app, bring Test A in range. | Heads-up notification and sound. Record whether audio played or only the notification. | Not tested |
| P4-3 | Silence button | During a sounding alert, tap Silence in the notification. | Sound and vibration stop at once. Notification stays or dismisses as designed. | Not tested |
| P4-4 | Snooze button | Tap Snooze on an alert. Keep the device in range. | No further alerts for that entry for the snooze time. Other entries still alert. Alerts resume after. | Not tested |
| P4-5 | Alert duration | Set duration to 10 s. Trigger an alert, do nothing. | Sound stops by itself after about 10 s. | Not tested |
| P4-6 | Per-entry sound | Give one entry a custom sound (system alarm, then a file). Trigger it and another entry. | Each plays its own sound. Custom file still plays after a reboot. | Not tested |
| P4-7 | Test alert button | Settings > Test alert, with app in foreground and then with the screen off (press, lock quickly). | Result text says played, blocked or failed. Record the result for each case. | Not tested |
| P4-8 | Alarm volume zero | Set alarm volume to 0. | Settings and Home show a warning. Raising the volume clears it after returning to the app. | Not tested |
| P4-9 | Do Not Disturb | Turn on Do Not Disturb (priority only). Trigger an alert. | Record whether sound and heads-up appear. Note the wording shown in Settings matches what happened. | Not tested |
| P4-10 | Android 17 hardening on | `adb shell cmd audio set-enable-hardening enable`. Trigger an alert with app closed, screen off. | Record whether sound plays. If blocked, the notification channel sound plays instead, once, never both. | Not tested |
| P4-11 | Android 17 hardening throw | `adb shell cmd audio set-enable-hardening throw`. Trigger an alert. | No crash. Alert still shown. Record logcat: `adb logcat -d | grep -i devicealert`. | Not tested |
| P4-12 | Android 17 hardening off | `adb shell cmd audio set-enable-hardening disable`. Trigger an alert. | Sound plays. Compare with P4-10. | Not tested |
| P4-13 | No double sound | In P4-10 and P4-12, listen for the sound once only. | Exactly one sound per alert. | Not tested |
| P4-14 | History | Trigger a few alerts. Open History, tap a row. | Rows newest first with label, name, address, signal, time. Details screen opens. Clear History asks to confirm, then empties. | Not tested |
| P4-15 | Notification tap | Tap the alert notification body. | App opens on that detection's Details screen. | Not tested |
| P4-16 | Cooldown | Keep a device in range 10 min. | One alert, not repeated until it was gone for the "gone" time and returns. | Not tested |
| P4-17 | Notifications blocked per channel | Disable the Alerts channel in system settings. | Home or Settings tells you; no crash. Record whether sound still plays. | Not tested |
| P5-1 | Resume after reboot | Monitoring on. `adb reboot`. Unlock (or not) and wait 2 min. Open Diagnostics. | Record whether the service is running without opening the app, and whether the event log shows "boot: resume start requested". If Android refused, a notification should offer to open the app. | Pass (owner, 2026-11-30, Android 16) |
| P5-2 | Reboot with monitoring off | Stop monitoring. Reboot. | Service does not start. Log shows "monitoring was off". | Not tested |
| P5-3 | Alert after reboot, no app opened | Do P5-1, do not open the app, bring Test A in range. | Record: detected or not, and whether sound played or only the notification (Android 17 boot start has no while-in-use audio). | Not tested |
| P5-4 | Update keeps monitoring | With monitoring on, install a newer build over it (`adb install -r`). | Log shows "app update: resume start requested". Service runs again. | Not tested |
| P5-5 | Diagnostics page | Open Diagnostics while monitoring. | Device line, permission states, restart count and event log are shown and match reality. | Not tested |
| P5-6 | Redacted export | Add an entry by MAC and one by name, trigger a detection, tap Share redacted log, send it to yourself. | Text contains no MAC addresses and neither the entry names nor device names. Send me the text if something is wrong. | Not tested |
| P5-7 | Clear event log | Tap Clear event log. | Log is empty. Monitoring unaffected. | Not tested |
| P5-8 | Overnight run | Monitoring on, charging or not, screen off 8 h, with a device that is in range part of the night. | Record Diagnostics and event log in the morning: scanner status changes, errors, whether detections happened. | Partial: service survived 9.7 h, 143 restarts, no errors; no detections exercised (owner, 2026-12-01, Android 16) |
| P5-9 | Battery exemption | Run P5-8 once without and once with the battery exemption. | Record the difference. | Not tested |
| P3-15 | Hidden OK items | Open Home with everything granted, then revoke one permission. | OK items are hidden; with all OK Home shows "Everything is set up"; revoking one shows only that item. | Not tested |
| P6-1 | Headphones only | Connect wired or Bluetooth headphones. Trigger an alert (Test alert and a real detection). | Sound plays only in the headphones, nothing from the phone speaker. Vibration still happens. | Not tested |
| P6-2 | Headphones unplugged mid-alert | Start an alert with headphones, then disconnect them. | Sound stops; it does not jump to the speaker. Vibration continues until the duration ends or Silence. | Not tested |
| P6-3 | No headphones | Disconnect headphones, trigger an alert. | Sound plays from the phone speaker. | Not tested |
| P6-4 | Headphones, audio blocked | With headphones connected, run `adb shell cmd audio set-enable-hardening enable`, trigger an alert from the background. | Heads-up notification only, no sound from the speaker. Diagnostics shows the headphone error text. | Not tested |
| P6-5 | Default sound | Fresh install, Test alert with no custom sound. | The phone's default alarm sound plays, repeated for the alert duration. | Not tested |
| P6-6 | Notification-sound fallback | With no headphones and hardening enabled, trigger an alert from the background. | The notification plays the phone's default alarm sound on the "Alert (sound fallback)" channel. | Not tested |
| P6-7 | Import pasted list | Watch list > Import list. Paste lines using a MAC, a name, and `My label, AA:BB:CC:DD:EE:FF`. | All added with the right type and label. Summary shows counts. | Not tested |
| P6-8 | Import duplicates and bad lines | Import the same text again, plus a line like `ZZ:YY`. | Existing devices are skipped and counted as duplicates. `ZZ:YY` is treated as a device name (not an error). | Not tested |
| P6-9 | Import from file | Save a .txt with one device per line, use Load from file. | Text fills the box and imports. | Not tested |
| P6-10 | Address prefix, add by hand | Add device > Address prefix, enter the first 3 bytes of a device you own (for example CC:61:E5). Screen on, bring the device in range. | Detected. The entry shows "Address starts with CC:61:E5" and the screen-on-only warning. | Not tested |
| P6-11 | Address prefix, screen off | Same entry, screen off 5 min, device in range. | Record the result. Expected from the design: not detected (software matching only works with the screen on). | Not tested |
| P6-12 | Address prefix, noise | Use a prefix many devices share. Set a minimum signal of -70. | Only nearby matching devices alert. Each alerts once per cooldown. | Not tested |
| P6-13 | Prefix import | Import `CC:61:E5`, `CC:61:E5:*` (duplicate) and `Brand, AA-BB-CC`. | Two prefix entries added, one duplicate skipped, label "Brand" used. | Not tested |
| P6-14 | Random address device | Use a phone or watch that rotates its address with a manufacturer prefix. | Record whether it matches. Expected: usually not, since random addresses do not carry the manufacturer prefix. | Not tested |
| P6-15 | Screen reader | Turn on TalkBack. Walk Home, Watch list, the device form and Settings. | Every control is announced with a meaningful label; the Enabled and Vibrate rows toggle by double tap on the row. | Not tested |
| P6-16 | Dark and light theme | Switch the system between dark and light, and use a large font size. | All text is readable, nothing is cut off, readiness warnings are still distinguishable. | Not tested |
| P7-1 | Classic discovery off | Fresh install, monitor with a Classic-only device (for example an older speaker in pairing mode) on the list. | Not detected, since Classic discovery is off by default. | Not tested |
| P7-2 | Classic discovery on, screen on | Turn on Classic Bluetooth in Settings. Put a discoverable Classic device in range, add it by MAC or name, screen on, wait 2 min. | Detected within a few minutes. Event log shows "classic discovery started". | Not tested |
| P7-3 | Classic discovery, screen off | Same, screen off 10 min. | Record the result. It may not work. | Not tested |
| P7-4 | Classic discovery vs LE scan | With Classic on and an LE entry on the list, watch for missed LE detections. | LE detection still works. Record any change. | Not tested |
| P7-5 | Classic discovery off again | Turn it off. | Event log shows "classic discovery stopped"; no inquiry runs. | Not tested |
| P7-6 | Neon theme | Open every screen in system light and dark mode, with a large font. | Neon dark theme everywhere, monospace text, all text readable, warnings and errors distinguishable. | Not tested |
| P8-1 | Export and re-import | Watch list > Export list, save the text (for example to Files or a note). Delete all entries, then Import the saved text. | Same devices come back with their labels (MAC and prefix) and default options. Name entries return with the name as label. | Not tested |
| P8-2 | Export privacy | Read the exported text before sharing it. | It contains your real MAC addresses and names, since it is your list. Nothing else (no app data). | Not tested |
| P8-3 | Add repeatedly | Add a device, save. Add another, save. Repeat 3 times, then edit the same entry twice in a row. Also add two devices from Scan nearby. | The form opens and stays open every time; nothing flashes and closes; edit shows the saved values. | Not tested |
| P9-1 | Check for updates | Settings > App updates > Check for updates (with a newer release published). | Shows the new version, size, notes; no crash with no network (shows an error). | Not tested |
| P9-2 | Install update | Tap Download and install, allow installs from this app if asked, confirm the Android prompt. | Download progress, Android install prompt, app updates in place keeping the watch list and settings. | Not tested |
| P9-3 | Automatic check | Turn on automatic check, publish a newer release, reopen the app. | Home shows an update banner; no repeated checks within 24 hours. | Not tested |
| P9-4 | Up to date | Check for updates on the newest version. | Says you have the latest version. | Not tested |
| P10-1 | Flash, screen off | Grant both permissions (Settings > Red screen flash). Lock the phone, screen off, trigger an alert. | Screen turns on over the lock screen with the pulsing red border and ALERT text, closes by itself after the alert length (5 to 30 s), screen can sleep again. | Not tested |
| P10-2 | Flash, phone in use | Use another app and trigger an alert. | Red flash appears on top (needs display over other apps); tap dismisses it. | Not tested |
| P10-3 | Without permissions | Revoke both permissions, trigger an alert with the screen off. | No flash; normal notification and sound as before. | Not tested |
| P10-4 | Flash off | Turn the switch off, trigger an alert. | No flash. | Not tested |
| P11-1 | Stable scan list | Open Scan nearby in a busy place and tap a device. | Rows do not move while you aim; the list updates about every 1.5 s; new devices appear at the bottom; Rescan clears it. | Not tested |
| P11-2 | Neon layout | Open every screen. | Compact layout, no clipped text or overlap with the status bar, top bar line animates, grid/scan backdrop visible. | Not tested |
| P11-3 | Active animation | Start monitoring. | Radar sweeps and ripples on Home, LIVE badge pulses in the top bar on every screen; stopping returns to the dim static dial. | Not tested |
| P12-1 | Sound plays once | Trigger an alert with the default and with a custom sound. | The sound plays once and stops when it ends (or at the Longest alert limit if it is longer); it never repeats. Vibration stops with it. | Not tested |
| P13-1 | Nearby list | Open Scan nearby. Try Signal, Newest and Name sorting, Hide unnamed and Pause. | Compact rows with signal bars and a strength meter; the list updates about every 1.5 s; Pause freezes it; watch-listed devices show WATCHED. | Not tested |
| P13-2 | Device details | Tap a device. | Sheet shows name, address, dBm, first and last seen. Unwatched: add by address or name opens the Add form prefilled. Watched: Remove deletes the matching entry after confirmation. | Not tested |
| P13-3 | Locate | Tap Locate (Geiger mode) on a nearby device and walk toward and away from it. | Click rate, needle, colour and COLD to VERY CLOSE label follow the signal; warmer/colder shows; SIGNAL LOST appears when it goes quiet; Mute works; screen stays on. | Not tested |
| P13-4 | Settings move | Open Settings and scroll to the bottom. | Battery help link is there; Home no longer shows it or the limits note. | Not tested |
| P14-1 | Scanner on Home | Open the app. | The nearby list is on Home and fills without pressing anything; rows are compact (name or best guess, address, vendor, dBm, bars). | Not tested |
| P14-2 | Pause and resume | Tap Pause, wait, tap Resume. | Pause freezes the list and stops scanning ("Paused"); Resume scans again. Leaving Home and coming back resumes unless paused. | Not tested |
| P14-3 | Identification | Look at unnamed devices and open their details. | Registered addresses show a vendor; randomized ones say so; Find My, Tile, AirPods-style advertisements get a type. Clues listed; nothing absurd. | Not tested |
| P14-4 | Add from details | Tap an unnamed device and add it by address. | The Add form is prefilled with the address and the best-guess name as the label. | Not tested |
| P14-5 | App size and speed | Install and open the app. | Opens without delay; the database (about 1.5 MB) does not slow the first screen. | Not tested |
| P15-1 | Name by address | Open a device's details, type a name, tap Save for this address. | The name shows in the list, the details sheet and Locate, and is still there after force-stopping and reopening the app. | Not tested |
| P15-2 | Name by advertised name | On a named device, type a name and tap Save for this name. | Every device advertising that exact name shows your name. An address name on one of them wins. | Not tested |
| P15-3 | Clear a name | Open the device, tap Clear name. | The row goes back to the advertised name or the database guess. | Not tested |
| P15-4 | Collapsible filters | Tap Filters on Home. | Sort, Hide unnamed and Scan again appear and hide; Pause stays visible; sorting by Name uses your names. | Not tested |
| P15-5 | Smaller Home layout | Look at Home. | The radar section and the Watch list, History and Settings buttons are visibly smaller, with nothing clipped. | Not tested |
| P16-1 | Group Apple rows | Stand near your iPhone with Filters open. Leave Group Apple on. | The Nearby Info and Find My rows from your phone merge into one row with a "+1 linked" badge. Tapping it lists the linked row. Turning Group Apple off splits them again. | Not tested |
| P16-2 | Grouping mistakes | Look at the weak Apple rows and rows from other people's phones. | Weak rows (below -85 dBm) are never merged. Note any wrongly merged rows with their signal values. | Not tested |
| P17-1 | Rule by type | Open a Tile, SmartTag or Find My row's details and tap Any: <type>. Save with a Minimum signal such as -60. Keep the screen on with monitoring started. | The entry is on the Watch list as a rule. Bringing any matching device close alerts once, even after its address changes. | Not tested |
| P17-2 | Rule needs screen on | Turn the screen off with only a rule entry. | No alert (rules need the screen on); the Watch list entry says so. | Not tested |
| P17-3 | Unknown tracker alert | Turn on Settings > Unknown tracker alert, start monitoring, keep the screen on with a Tile, SmartTag or AirTag-type tag near you for about 10 minutes. | An alert named Possible tracker nearby fires once. Note battery use and any false alerts from phones next to you. | Not tested |
| P17-4 | Tracking badge | Leave Home open next to a tracker-type signal for 10 minutes. | The row shows TRACKING? and its details sheet explains it. | Not tested |
| P17-5 | Steadier Apple grouping | Watch your iPhone's Nearby Info and Find My rows for a few minutes. | The merged row stays merged and does not flicker as the signal moves a few dB. | Not tested |
| P17-6 | Seen devices | History > Seen devices after a few minutes of scanning; restart the app. | Named and fixed-address devices are listed with first and last seen, visits and signal range, and are still there after the restart. A NEW badge appears on a new fixed-address device only after the history has about 20 devices. | Not tested |
| P17-7 | Back up and restore | Watch list > Back up, send the file to yourself. Delete an entry and a device name, then Import and load the file. | Entries return with all their options (cooldown, signal, enabled); names return; duplicates are skipped; custom sounds are not restored. | Not tested |
| P18-1 | Details sheet fits | Open details for a named, an unnamed and a watched device on a small and a normal screen. | Everything is reachable: the sheet scrolls to the last button, nothing is cut off. | Not tested |
| P18-2 | Question-mark tips | Tap the ? next to Identified, signal, Add by address, Add by name and in Settings. | Each opens a short explanation dialog that closes with OK. | Not tested |
| P18-3 | Rename | Tap Rename in the sheet header. | The name editor opens and closes; saving still works as in P15-1. | Not tested |
| P19-1 | Screen-off rule | Add a rule from a device's sheet (needs the "co" company hint, so the rule note says it works with the screen off). Lock the phone, bring a matching device near. | Alert fires with the screen off. | Not tested |
| P19-2 | Screen-off tracker alert | Settings > turn on tracker alerts and "also with the screen off". Lock the phone, carry a tracker tag with you for 10+ minutes. | A tracker alert appears with the screen off. Note the battery cost. | Not tested |
| P19-3 | This is mine | Open a flagged tracker's sheet, tap "This is mine". | It no longer triggers tracker alerts or the badge; it is listed in Settings > Ignored devices and Remove brings it back. Survives an app restart and a backup/restore. | Not tested |
| P19-4 | AirTag away from owner | Scan near an AirTag that is away from its owner, and one near its owner. | Away one is labelled "AirTag (away from its owner)"; the label is a best guess. Ordinary iPhones/AirPods are not labelled as trackers. | Not tested |
| P19-5 | Quick Settings tile | Add the DeviceAlert tile to Quick Settings. Tap it with monitoring off, then on. | Monitoring starts and stops; the tile shows On/Off; if Android blocks the start from the background, the app opens instead. | Not tested |
| P19-6 | Battery and clock | Open Home. Plug and unplug the charger. | Time and battery % show beside the Live badge, update, and show a bolt while charging. | Not tested |
| P19-7 | Sounds off | Settings > turn off "Alert sounds", press Test and trigger a real alert. | No sound; vibration, flash and notification still work; turning it back on restores sound. | Not tested |
| P19-8 | Category filter | Nearby > Filters: tap a category chip such as Trackers or Audio. | Only that category is listed; counts on the chips match; "All types" restores the list. | Not tested |
| P19-9 | Category rule | Open a device's sheet, tap "Any in category: ...". Bring a different device of the same category near. | The watch list shows "Any device in category"; the other device alerts (screen on, or off if the rule has a company hint). | Not tested |
| P20-1 | Signal graph | Open Locate on a nearby device and walk toward/away for a minute. | The "Last minute" graph scrolls, the line rises as you approach, a ring marks the peak and the peak dBm is shown. | Not tested |
| P20-2 | Vibration pulses | Locate > turn on Vibration pulses (with Mute on). | Short buzzes follow the click rhythm, faster and stronger when closer; turning it off or leaving the screen stops them. | Not tested |
| P20-3 | Smoothing | Locate with a steady device; wave your hand over the phone. | The needle ignores single wild readings but follows a real, lasting change. | Not tested |
| P20-4 | Range setting | Locate > switch Far / Normal / Close-up at the same distance. | Far makes the needle sit higher at weak signal; Close-up needs you right next to the device for a full needle. | Not tested |
| P20-5 | Compass walk | Locate > Compass walk, hold the phone flat and turn slowly around once. | Bars grow in each direction; the green bar points toward the strongest signal; Reset directions clears them. Note any wrong north (needs sensor calibration). | Not tested |
| P20-6 | Keep screen on | Locate with Keep screen on off, wait for the screen timeout. | Screen sleeps when off, stays awake when on. | Not tested |
| P20-7 | Follow after address change | Locate an AirPods case or iPhone with a random address; wait for the address to rotate (up to ~15 minutes) or turn its Bluetooth off/on. | After signal loss the screen switches to the new address and shows the "now following" note. Wrong follows should be rare; report any. | Not tested |
| P20-8 | Security category | Nearby > Filters > Security and tactical near a security camera, body camera, Flipper or tactical gear (if available). | Matching devices are listed under that chip; adding the category rule alerts for them. | Not tested |
| P21-1 | Weather sensor readings | Scan near a Govee, SwitchBot meter, RuuviTag, Xiaomi thermometer with custom firmware, or an Eddystone beacon. | The Nearby row shows e.g. "21.4 °C · 48 % · 🔋87 %" and the details sheet has a Readings panel. Compare with the device's own display and note which models are right or wrong. | Not tested |
| P21-2 | iBeacon / AirPods battery | Open the sheet for an iBeacon and for AirPods with the case open. | iBeacon shows UUID, major/minor; AirPods show pod and case battery percentages (pod A/B order is not known). | Not tested |
| P21-3 | Raw data | Open any device sheet > Raw data, then Copy and paste somewhere. | Name, flags, TX power, services, manufacturer and service data in hex, and the full advert bytes; Copy puts it on the clipboard. | Not tested |
| P21-4 | Read details (GATT) | On a device that allows connections (a fitness band, thermometer, speaker) tap Read details. | After a few seconds a list of device name, model, firmware, battery or sensor values and services appears; on devices that refuse, a clear message appears. Note failures and battery use. | Not tested |
| P21-5 | Identification evidence | Open the "?" next to Identified. | The clues list the exact manufacturer data bytes and the matching rule (pattern or id). | Not tested |
| P22-1 | Watch whole categories | Settings > Watch whole categories: turn on Security and tactical (or Wearables), start monitoring with the screen on, bring such a device near. Also keep one normal watch list entry enabled. | The category device alerts under "Any security and tactical" (each device once, again after it leaves and returns); the normal entry still alerts; turning the chip off stops those alerts. Works with no watch list entries at all. | Not tested |
| P23-1 | Start-up sound and credits | Force-stop the app and open it; then Settings > Credits. Also turn off Alert sounds and reopen. | The short intro sound plays once at start (not when rotating or coming back from another screen) and not when alert sounds are off. Credits shows the DRAGON-STUDIO / Pixabay attribution and both links open. | Not tested |
| P24-1 | New-device sound | Settings > turn on "Sound when a new device is found"; tap each sound chip to preview. Open Nearby/Home and bring a new device into range. | Each chip plays its sound; a sound plays when a new device first appears (each new device plays immediately and cuts off the previous one); nothing plays when the switch is off or Alert sounds is off; the Whoosh is the default choice. Credits mentions the whoosh. | Not tested |
| P25-1 | Auto-read device names | Settings > "Read names of unnamed devices" on (default). Open Home or Nearby near several unnamed devices (for example one that showed a name only after Read details). Wait about a minute. | Unnamed non-Apple devices gain their name in the list one at a time (name appears without tapping anything); Apple devices and trackers are never connected to; with the switch off nothing connects. Note any battery or Bluetooth problems and devices that never resolve. | Not tested |
| P25-2 | Version on Home | Open Home. | The app version (for example v0.15.0) shows in small print under the title. | Not tested |
| P26-1 | Heartbeat new-device sound | Settings, choose Heartbeat (it is the default on a fresh install). Walk near a new device. | A soft "lub-dub" plays at once and is cut off by the next new device. Existing installs keep the sound they had chosen. | Not tested |
| P26-2 | Saved names | Let the app read an unnamed device's name, close the app completely, reopen. | The name is still shown and the app does not connect to that device again. | Not tested |
| P26-3 | Update keeps data | Install 0.16.0 over 0.15.0. | Watch list, history and settings are intact (database upgrade 3 to 4). | Not tested |
| P26-4 | Sensor history | Keep Home scanning near a weather sensor for 10+ minutes, open Sensors. | The sensor is listed with temperature/humidity/battery and a graph that fills in, one value a minute. | Not tested |
| P26-5 | Sensor alert | On a sensor, add "goes above" a value just under the current reading, with Home scanning. | A notification and alarm sound fire, then not again for 10 minutes. | Not tested |
| P26-6 | Sensor alert limits | Switch the screen off with the same rule active. | Nothing is promised: record what happens (alerts are only checked while the app is open and scanning). | Not tested |
| P26-7 | What's this device? | Open an unnamed or odd device, tap Show matches. | Closest matches with reasons and scores; the web button opens the browser with a search and sends nothing else. | Not tested |
| P26-8 | Remote ID | Near a drone that broadcasts Remote ID over Bluetooth, open its sheet. | Type shows Drone (Remote ID); readings show ID, status and position. Category Security. | Not tested |
| P26-9 | Bigger database | Scan near a Govee/Xiaomi/SensorPush thermometer or a smart lock. | They get a sensible type instead of "unknown". | Not tested |
| P26-10 | Walk map | Locate, tap Walk map, allow location, walk 20 m around the device. | A track draws, coloured by signal; the strongest spot is ringed and the text gives distance and direction. | Not tested |
| P26-11 | Walk map, GPS off | Turn Location off, tap Walk map. | A clear message says GPS is off; nothing crashes. | Not tested |
| P26-12 | Make it ring | Locate a keyfob or other Find-Me device, tap Ring. | The device beeps; Stop ring silences it and disconnects. | Not tested |
| P26-13 | Ring unsupported | Tap Ring on an AirTag/Tile/phone. | A clear message says the device has no Immediate Alert service (or could not connect). | Not tested |
| P26-14 | Name editor layout | Save a name for a device, reopen its sheet and Rename. | Both save buttons show their full text; Clear name is on its own line. | Not tested |
| P26-15 | Model in list | Open a device, tap Read details, close the sheet. | The list row shows the model number on its own line and the device name as title; both survive an app restart. | Not tested |
| P27-1 | Auto models | Leave Home scanning near several named Bluetooth devices for a few minutes. | Some rows gain a model line (for example a laptop or headset). Apple devices and trackers do not. | Not tested |
| P27-2 | Auto-read cost | Same, watch battery and the scan list. | Scanning stays smooth; note any slowdown or odd battery use. | Not tested |
| P27-3 | Forget names and models | Settings, Forget saved names and models, confirm. | Read names and models disappear from the list at once and after a restart; names you typed stay. | Not tested |
| P27-4 | Backup and restore | Add a sensor alert, read a device model, share the backup, forget names, delete the alert, restore the file. | Names, models and the sensor alert come back; restoring twice adds no duplicate alert. | Not tested |
| P28-1 | Teach the app | Open an unknown device, Show matches, pick a clue, type a type, Save this rule. | The row and filters show your label at once; other devices matching the clue get it too. | Not tested |
| P28-2 | Remove taught rule | Settings, Remove on a taught rule. | Devices go back to their built-in label. | Not tested |
| P28-3 | Friendly model | Tap Read details on a Mac or iPhone, close the sheet. | List row shows e.g. "MacBook Pro 13-inch (M1, 2020) · MacBookPro17,1"; its type becomes Computer and it appears under Phones and computers. | Not tested |
| P28-4 | BTHome | Near a BTHome sensor (or a phone app advertising BTHome), open its sheet. | Readings show battery/temperature/etc. | Not tested |
| P28-5 | Matter setup | Near a new Matter device in pairing mode, open its sheet. | A "Matter setup" reading with discriminator, vendor and product. | Not tested |
| P28-6 | Update device rules | Settings, Update device rules (online). | A clear result line: up to date, updated, or the reason it failed. Nothing crashes offline. | Not tested |
| P28-7 | Combined rules | Near a keyboard/mouse offering HID and battery services. | Identified as Input device even without a name. | Not tested |
| P29-1 | Collection grows | Open Home and leave scanning for a few minutes with several devices around, then open Collection. | Recognised devices appear (not only watch-listed ones). The count header matches the list. | Not tested |
| P29-2 | Service adds devices | Start monitoring with the screen off for a while, then open Collection. | Watch-listed devices seen meanwhile have a newer Last seen and more sightings. | Not tested |
| P29-3 | Rotating addresses | Scan near phones/earbuds for 10+ minutes. | Unnamed rotating-address devices show as a few "(rotating address)" group rows, not hundreds of rows. | Not tested |
| P29-4 | Collection screen | Search, filter by category/type/vendor, try every sort, toggle favorites and rotating groups, Clear. | List and count update correctly each time. | Not tested |
| P29-5 | Sheet or detail | Tap a device that is nearby; tap one that is not; long-press any. | Nearby opens the device sheet; not nearby opens the detail screen; long press always opens detail. | Not tested |
| P29-6 | Detail screen | Open a device seen on several days; set your own name, notes and favorite; go back and reopen. | Facts and day history are shown; name, notes and favorite are kept after an app restart. | Not tested |
| P29-7 | Stats | Open the stats panel. | Total, new this week, by category and the types-collected checklist look right and update after new devices appear. | Not tested |
| P29-8 | Retention | Settings: choose 5,000 cap or 3 months. | The collection is trimmed at once; favorites stay. Choosing Forever / 20,000 trims nothing. | Not tested |
| P29-9 | Forget collection | Settings, Forget collection, Cancel, then again and confirm. | Cancel changes nothing; confirm empties the collection (also after restart). Watch list and typed names stay. | Not tested |
| P29-10 | Backup with collection | Share a backup, Forget collection, restore the file. | Devices, notes, favorites and day history come back; restoring twice changes nothing. | Not tested |
| P29-11 | Large backup | With thousands of devices, share a backup and restore it. | The share works (as a file), import does not freeze or cut the file off. | Not tested |
| P29-12 | CSV export | Collection, Export CSV, open the file in a spreadsheet. | One row per device with sensible columns; names starting with = + - @ show as text. | Not tested |
| P29-13 | Upgrade from 0.18.0 | Install over 0.18.0 with existing seen devices. | App starts, old devices appear in Collection with days and type filled in, nothing is lost. | Not tested |
| P29-14 | Home layout | Open Home on the phone. | The five tiles (including Collection) fit and are readable at normal and large font sizes. | Not tested |
| P29-15 | Forget names also clears reads | Settings, Forget saved names and models. | Read names/models vanish from Collection rows too; the devices stay. | Not tested |
| P30-1 | Nav buttons at top | Open Home. | Watch, History, Sensors, Collect, Settings sit directly under the title, above the status card; every label fully readable, none clipped. | Not tested |
| P30-2 | Long names wrap | Look at long-named rows (Nearby Info, Find My network, Motorola Mobility…). | Names and detail lines wrap onto extra lines instead of ending in "…". | Not tested |
| P30-3 | Status card text | Start monitoring; read the status card. | Scanner and Last detection text wraps fully, no "…". | Not tested |
| P31-1 | New-device sound, screen off | Settings: switch on "Sound when a new device is found" and Alert sounds. Start monitoring, turn the screen off, then switch on a Samsung, Apple, Microsoft or Google device that has not been seen since monitoring started. | The chosen sound plays once for it with the screen off. Nothing plays when the switch is off. Devices from other makers sound only after the screen is turned on. | Not tested |
| P31-2 | Screen-off sound skips random addresses | Same setup; keep an AirTag or iPhone nearby with the screen off for a few minutes. | The sound does not repeat over and over for the same Apple device as its address changes. | Not tested |
| P31-3 | Keep screen always on | Settings: switch on Keep screen always on; leave the app open and idle past the phone's screen timeout; switch it off and wait again. | With the switch on the display stays on while the app is showing; with it off the screen times out as usual. | Not tested |
| P31-4 | Ignore a device | Tap a device in the scan list, choose "Ignore this device (hide from list)". Then Settings > Hidden devices > Show. | The device leaves the list at once (also while paused) and makes no new-device sound; Show brings it back; it still appears in Collection. | Not tested |
| P32-1 | Vehicle Wi-Fi switch | Settings: switch on "Find Wi-Fi networks from vehicles", go back to Home; switch it off again. | A CARS tile appears next to the other tiles while the switch is on, and disappears when it is off. All tile labels still fit. | Not tested |
| P32-2 | Cars screen finds a car hotspot | Turn on a car's built-in Wi-Fi hotspot (or a dash cam / wireless CarPlay adapter), open Cars nearby. | Within about a minute the network appears under Vehicles with a sensible make and kind; tapping shows the address and the reason. | Not tested |
| P32-3 | Cars screen, ordinary networks | Open Cars at home; choose "All networks". | Home routers and phone hotspots appear only under Other networks, not as vehicles. Signal and "s ago" update. | Not tested |
| P32-4 | Cars screen problems | Deny location / turn location off / turn Wi-Fi and Wi-Fi scanning off, then open Cars. | A red panel explains the problem; its button fixes it, and scanning starts when you come back. | Not tested |
| P32-5 | Scanning stops off screen | Open Cars, then go Back or turn the screen off; check Diagnostics or battery use. | No Wi-Fi scans are requested once the screen is left. | Not tested |
| P33-1 | Cars in the main list | Switch on vehicle Wi-Fi in Settings, stand near a car hotspot / dash cam, open Home. | The network appears at the top of the nearby list with a car icon, WI-FI tag and make; tapping opens Cars. Pause hides no rows but stops Wi-Fi scans; a type filter other than Vehicles hides it. | Not tested |
| P33-2 | Category icons | Open Home and Collection with a mix of devices (earbuds, watch, phone, tag, unknown). | Each row starts with a small icon that fits its type; unknown devices show the signal icon; rows stay aligned and text is not cut off. | Not tested |
| P33-3 | Switch off | Switch vehicle Wi-Fi off and return to Home. | No car rows and no Cars tile; no Wi-Fi scans requested. | Not tested |
| P34-1 | Mine silences category alerts | Watch the Audio category in Settings, start monitoring, mark your earbuds "This is mine", then bring them in range. | No alert for the earbuds; another audio device still alerts. The earbuds row shows MINE. | Not tested |
| P34-2 | Mine but on the watch list | Add the same earbuds to the watch list by address (or exact name). | They alert as a watched device again. | Not tested |
| P34-3 | Mine and new-device sound | Switch on the new-device sound, mark a device as mine, restart the app with it nearby (screen on and off). | No new-device sound for it. | Not tested |
| P34-4 | My devices in Settings | Settings > My devices > Remove. | The device leaves the list, loses the MINE tag and alerts by category again. | Not tested |
| P34-5 | Single-line list | Home > Filters > 1-line; then switch it off; restart the app with it on. | Each device and car row is one small line (icon, name, tags, type/maker, address, age, dBm), many more rows fit, tapping still opens the sheet; off restores the normal rows; the choice survives a restart. | Not tested |
| P35-1 | Hide by name | Open a named device's sheet, tap "Hide every device named …". | It and any other device with that name leave the list at once (also while paused); no new-device sound for them. | Not tested |
| P35-2 | Hide by type | Open e.g. a pair of earbuds, tap "Hide every device of type …". | All devices of that type leave the list, including ones that change address; other types stay. | Not tested |
| P35-3 | Remove a hide rule | Settings > Hide rules > Show. | The devices come back to the list. | Not tested |
| P36-1 | Hide rule form | Settings > Hide rules: add "Name contains" with part of a nearby device's name; add Category > Smart home. | Matching devices leave the scanner list at once; each rule is listed; Show removes it. | Not tested |
| P36-2 | Hide category from sheet | Open a device's sheet, tap "Hide all … devices". | Every device of that category leaves the list. | Not tested |
| P36-3 | Watch a car | Cars, tap a car, Watch this car, save. Start monitoring, take the phone away from the car for 40+ min, come back with the screen off. | An alert with the car's label arrives (it may take up to ~30 min with the screen off; immediately-ish with the screen on). | Not tested |
| P36-4 | Vehicles in collection | Switch vehicle Wi-Fi on, open Home near a car hotspot, then Collection, filter Vehicles. | The car network is listed as Vehicle Wi-Fi with its make; it stays after "Update device rules". | Not tested |
| P36-5 | Backup with hidden devices and rules | Hide a device and add a hide rule, share a backup, remove both, restore the backup. | Both come back; "My devices" and read names are unchanged. | Not tested |
| P36-7 | Two-line rows | Open Home with many devices, including long names and ones without Ring. | Every row is at most two lines (name; tags and time); no address or maker on the row; dBm and the buttons line up; long names end in "…"; the sheet still shows everything. | Not tested |
| P36-6 | Upgrade | Install 0.26.0 over 0.25.0. | Settings, hide rules, my devices and the collection are kept. | Not tested |

## Log template

```
Date:
Phone / Android version:
App version:
Test #:
Result: Pass | Fail | Not tested
Notes (what happened, screen state, adb output):
```
