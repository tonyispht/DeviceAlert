## DeviceAlert 0.16.0 (pre-release)

**New**
- Heartbeat sound for new devices, now the default (fresh installs; an existing choice is kept). Pick any sound in Settings.
- Names stay: names the app reads from devices are saved on the phone, so each device is only connected to once.
- Sensors screen (Home, "Sensors"): temperature, humidity, pressure and battery heard from weather sensors are recorded once a minute for a week, with graphs (1 h to 7 d) and min/max. Add alerts per device: goes above, drops below, or stops reporting for N minutes. Alerts are only checked while the app is open and scanning, not with the screen off or the app closed.
- What's this device?: in a device's sheet, the closest matches from the built-in database with the reason for each. A button opens a web search in your browser; the app sends nothing itself.
- Bigger database: more weather and home sensors (Govee, Xiaomi, Qingping, SensorPush, ThermoPro, Inkbird, MEATER, BlueMaestro, BTHome and more), more security, tactical and lock vendors, more hacking-tool names, and Remote ID drones (decodes ID, status, position, speed, altitude, operator position) in the Security category.
- Locate, Walk map: records GPS fixes with signal strength as you walk, draws the track (north up, coloured by signal), rings the strongest spot and says how far and which way it is.
- Locate, Ring: makes devices that support the standard Immediate Alert service beep (keyfobs and similar). AirTag, Tile and Fast Pair devices do not support it and say so.

**Changed**
- Database upgrade 3 to 4 (new tables for names, sensor readings, sensor alerts). Your data is kept.

Untested on hardware: all of it (docs/TESTING.md P26-1 to P26-13). Sensor readings from some brands are decoded from public layouts and may be off until compared with the device's own display. Remote ID and Ring are the least certain.
