## DeviceAlert 0.15.0 (pre-release)

**New**
- Automatic names: while the scanner list is open (Home or Nearby), the app now connects to unnamed devices one at a time, reads the name they only give out over a connection, and shows it in the list. It goes strongest signal first, skips Apple devices and trackers, tries each device at most twice (the second time only after 10 minutes), and stops when switched off in Settings ("Read names of unnamed devices", on by default, with a "?" explaining it).
- The app version now shows in small print under the title on the main screen.

Untested on hardware: how many devices resolve, battery use, and whether connecting disturbs scanning (docs/TESTING.md P25-1, P25-2). Names read this way live for the current run of the app only, you can still Rename to keep one.
