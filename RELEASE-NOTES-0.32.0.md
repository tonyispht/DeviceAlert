# DeviceAlert 0.32.0

## New
- **Map** (Home > Map): see where each device was heard. Tap a dot for its name, signal and time, or open it in your maps app.
- One device at a time from its collection entry or an alert ("Show on map").
- **Record** (off by default) notes GPS positions while the app is scanning. Nothing from before you turn it on can be shown.
- **Streets** (off by default) draws OpenStreetMap behind the dots and needs internet. The map server sees which area you view.

## Notes
- A dot is where your phone was when it heard the device, not exactly where the device is. A red dot means a strong signal, so closer.
- Cars on Wi-Fi are mapped too; other Wi-Fi networks are not.
- Recording uses GPS, so it costs battery.
- Positions are not included in backup files.
- If Android restarts monitoring in the background, recording may pause until you open the app, unless location is allowed all the time.
- Tested with unit tests, lint and a build. Not yet tested on a phone: see docs/TESTING.md, "0.32.0".
