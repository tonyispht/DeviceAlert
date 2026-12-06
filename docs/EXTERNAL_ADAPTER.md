# External USB Bluetooth adapter

DeviceAlert can scan through a USB Bluetooth adapter plugged into the phone's USB port (OTG), as well as through the phone's own Bluetooth.

## What it gives you
- Every advertisement is software-matched, so name "contains", ignore-case, address prefix and device rules work with the screen off.
- No hardware filter limits and no Android scan rate limit.
- Extended (Bluetooth 5) advertising and the Coded PHY when the adapter supports them; otherwise legacy scanning.
- Feeds the main list, the monitoring service, the collection and the new-device sound.

## How it works
The app speaks HCI over the USB Host API (no root): commands go in class control requests, events come on the interrupt endpoint. It resets the adapter, reads its version, enables LE reports and starts an active scan with the Scan mode chosen in Settings. Settings > External Bluetooth adapter shows the state.

## Limits
- Adapters that need a firmware upload (many Realtek and Broadcom models) answer Reset but cannot scan, or do not answer. The app cannot load firmware; Diagnostics shows the reason. Adapters that work without firmware (many CSR8510 types) should be fine.
- While the adapter is used, Android's own Bluetooth stack does not use it: it is for scanning only, not for headphones.
- With the screen off the phone must stay awake to read the adapter. A switch (on by default) holds a partial wake lock while the monitoring service scans through it. This uses battery, and the adapter draws power from the phone.
- USB permission lasts until the adapter is unplugged unless you tick "Always open DeviceAlert" in the Android dialog.
- Both scanners may hear the same device; the signal strength can then alternate between the two.

## Tests (all Not tested on hardware)
- P37-1 Plug in the adapter, open Settings > External Bluetooth adapter, switch on. Expect the Android permission dialog, then status Scanning with the controller line.
- P37-2 Open the main list: devices appear; compare with the adapter unplugged.
- P37-3 Start monitoring with a watched device, turn the screen off for 15 min, bring the device into range. Expect an alert.
- P37-4 Watch entry "name contains" with the screen off. Expect an alert (the phone's own scanner cannot do this).
- P37-5 Unplug during scanning. Expect status No adapter, no crash; plug back in, scanning resumes.
- P37-6 Deny USB permission. Expect Needs permission and the Allow button.
- P37-7 An adapter that needs firmware. Expect a clear error line, no crash.
- P37-8 Phone Bluetooth off, adapter on. Expect the main list to keep working.
- P37-9 Change Scan mode while scanning. Expect the session to restart.
- P37-10 Overnight with the wake lock on and off; compare battery and gaps.
