## DeviceAlert 0.26.0

**New**
- Smarter hiding. Settings > Hide rules has an "Add a hide rule" form: hide devices whose name **is**, **starts with** or **contains** some text, a **type**, or a whole **category** such as Smart home. "Starts with" and "contains" catch devices whose name ends in a changing number. Each device's sheet also has a "Hide all … devices" button for its category.
- Watch a car. On the Cars screen, tap a car and choose **Watch this car**. It is added to the watch list by its network's address, and while monitoring runs you get an alert when it is heard again after being away about 35 minutes.
- Vehicle networks in the collection. With vehicle Wi-Fi switched on, every car network heard (on screen or by the monitoring service) is saved to the collection as a "Vehicle Wi-Fi" device under Vehicles, with its make guess, days seen and sightings.
- Backups now include hidden devices and hide rules. Restoring adds them to the ones already on the phone.

**Changed**
- Cleaner main list. Each device takes at most two lines of smaller text: type icon, signal bars, the device's name, then its tags (NEW, WATCHED, MINE, TRACKING?) and when it was last heard, the dBm number, and the read details / locate / ring buttons. The address, maker and other details moved off the row; tap a device to see them in its sheet. Rows without a ring button keep the space, so the numbers and buttons line up. Car Wi-Fi rows use the same layout.
- Rewritten README: what the app does today, how to install from Releases, and troubleshooting.
- More reliable builds: GitHub builds now reuse downloaded tools and retry downloads that fail for a moment. Twice in recent builds a short GitHub glitch failed a release until it was re-run.

**Notes**
- With the screen off, Android lets a background app scan Wi-Fi only about once every 30 minutes, so the monitoring service mostly relies on scans the phone makes anyway. A watched car can be noticed late, or missed if it only passes by. With the screen on, the app's own scans run about every 30 seconds.
- Watching a car uses its hotspot's address. If the car's network changes address (rare), add it again.

Untested on hardware: all of it (see P36-1 to P36-7 in docs/TESTING.md).
