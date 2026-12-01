## DeviceAlert 0.10.0 (pre-release)

**New**
- Device rules and tracker alerts can now work with the screen off, using hardware manufacturer filters (rules that carry a company hint; trackers watch Apple and Samsung/SmartTag adverts). New Settings switch for screen-off tracker alerts.
- "This is mine": mark a device as yours so it never raises tracker alerts. Persistent, listed in Settings > Ignored devices, included in backups.
- AirTag away from its owner: Find My status bits now label AirTags and Find My accessories, and stop calling ordinary iPhones/AirPods trackers.
- Quick Settings tile to start/stop monitoring.
- Home shows the phone's battery percentage and the time.
- Alert sounds on/off switch (vibration, flash and notification still work).
- Device categories: filter Nearby by category (Trackers, Audio, Watches and fitness, Phones and computers, Cameras and drones, ...) and watch a whole category with one rule.
- Removed the cricket sound from the repository history.

**Untested on hardware** (see docs/TESTING.md P19-1 to P19-9): the wildcard manufacturer filter with the screen off, Find My status-byte labels, tile start from the background, battery use of screen-off scanning, category grouping accuracy.
