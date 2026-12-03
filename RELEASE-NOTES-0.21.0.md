## DeviceAlert 0.21.0

**New**
- The new-device sound now also plays with the screen off while monitoring is running. Android does not deliver unfiltered Bluetooth scan results with the screen off, so with the screen off the app listens through hardware filters for Apple, Samsung, Microsoft and Google devices (plus your watch list). Devices from other makers sound once the screen is on. Devices that use a changing random address (mostly Apple) are skipped with the screen off, so one device does not sound again and again.
- Settings has a new "Keep screen always on" switch. While the app is open and on screen, the display does not turn off.
- A device can now be ignored from its sheet ("Ignore this device (hide from list)"). Ignored devices are left out of the scanner list and never play the new-device sound. Settings lists them under "Hidden devices", where each one can be shown again. This is separate from "This is mine", which only silences tracker alerts.

**Notes**
- Ignoring works by address, so a device that changes address regularly may come back under a new one. Hidden devices are not part of the backup file yet.
- Installs over 0.20.0 and later releases signed with the same key keep their data.

Untested on hardware: all of it (see P31-1 to P31-4 in docs/TESTING.md).
