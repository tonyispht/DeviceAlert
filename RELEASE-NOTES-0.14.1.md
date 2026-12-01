## DeviceAlert 0.14.1 (pre-release)

**Change**
- The new-device sound now plays the instant a device is first seen (it no longer waits for the list to refresh), and every new device interrupts the previous new-device sound and plays its own straight away. The 400 ms rate limit is gone, so a burst of new devices is a rapid series of cut-off sounds.

Untested on hardware: how fast it feels and how it sounds in a crowded place (docs/TESTING.md P24-1).
