## DeviceAlert 0.9.0 (pre-release)

- **Alert by device type or vendor.** In a device's details, tap "Any: <type>" or "Any device from: <vendor>" to add a rule. It matches by what the database thinks the device is, so it keeps working when a random address changes. Use Minimum signal to alert only when one is close. One alert per cooldown per rule. Needs the screen on.
- **Unknown tracker alert (off by default, Settings).** Alerts when a tracker-type signal (Find My, Tile, SmartTag and similar) stays strongly near you for about 10 minutes. Scans broadly while the screen is on; does nothing with the screen off. Home also marks such rows TRACKING?. It is a guess: a nearby phone can look the same, and a tracker that changes address often can be missed.
- **Steadier Apple grouping.** Rows already merged stay merged while the signal wobbles.
- **Seen devices** (History > Seen devices). First and last seen, visits and signal range for devices with a fixed address or a name, kept 60 days (up to 3000). A NEW badge marks a new fixed-address device.
- **Back up** (Watch list). One file with the watch list (all options) and your device names. Restore it with Import (paste or load the file). Custom sounds are not included.

Untested on hardware: docs/TESTING.md, P17-1 to P17-7.
