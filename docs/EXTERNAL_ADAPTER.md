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
- Adapters that need a firmware upload answer Reset but cannot scan, or do not answer. Since 0.27.1 the app loads firmware for Realtek RTL8761BU adapters (TP-Link UB500 and similar; file bundled under `assets/rtl_bt/`, see THIRD_PARTY_NOTICES.md). Other Realtek chips and Broadcom adapters that need firmware are not supported; Settings shows the reason. Adapters that work without firmware (many CSR8510 types) need nothing.
- While the adapter is used, Android's own Bluetooth stack does not use it: it is for scanning only, not for headphones.
- With the screen off the phone must stay awake to read the adapter. A switch (on by default) holds a partial wake lock while the monitoring service scans through it. This uses battery, and the adapter draws power from the phone.
- USB permission lasts until the adapter is unplugged unless you tick "Always open DeviceAlert" in the Android dialog.
- Both scanners may hear the same device; the signal strength can then alternate between the two.

## Realtek firmware (0.27.1)
A Realtek RTL8761 starts in a ROM state (HCI revision 0x000B, LMP subversion 0x8761) that accepts setup and scan commands but reports no advertisements. After the first HCI Reset the app reads the chip's ROM revision (vendor command 0xFC6D), cuts the matching patch out of `rtl8761bu_fw.bin`, replaces its last four bytes with the file's version, appends `rtl8761bu_config.bin`, and sends it in 252-byte pieces with vendor command 0xFC20 (last piece flagged with bit 7). It then resets again; the patched chip reports a different LMP subversion. The patch is lost when the adapter loses power, so this runs every time the adapter is plugged in. Settings shows the raw numbers ("HCI 10 rev 0x000B, LMP 0x....") and "firmware loaded", plus counters of adapter events and advertising reports.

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
- P38-1 TP-Link UB500 (RTL8761BU), phone Bluetooth on, a phone or earbuds in pairing mode nearby: switch the adapter on. Expect status Scanning with "firmware loaded" in the version line and advertising reports above 0 within seconds.
- P38-2 Unplug and replug the UB500. Expect the firmware to be loaded again and scanning to resume.
- P38-3 Settings shows a Realtek line with an LMP value other than 0x8761 and no "firmware loaded" (already patched): expect scanning without a firmware step.
- P38-4 An adapter of another make that needs firmware: expect a clear error line, no crash.
