# DeviceAlert 0.33.2

Fixes for things that only worked while the main screen was open.

- The app now keeps scanning on every page (Map, Settings, History and the rest), not just the main screen. Pause still stops it.
- The map gets new dots within a few seconds while it is open. Record must be on.
- With monitoring on and the app closed, the new-device sound now plays with the screen on as well as off, and devices that are not on your watch list are heard.

Limits that stay:
- With the app closed, nothing is scanned unless monitoring is started.
- With the app closed, devices that change their address (most phones) do not make the new-device sound, or one phone would sound again and again.
- With the screen off, Android only lets the app hear certain makers' devices and trackers.
- Listening to everything in the background uses more battery. It happens only with the new-device sound or Record on (or tracker alerts or Guard, as before).
