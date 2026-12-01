## DeviceAlert 0.13.0 (pre-release)

**New: watch whole categories**
- Settings > Watch whole categories: pick Security and tactical, Wearables, Phones and computers, Trackers, Audio and so on, and every device of that kind alerts. Your watch list entries keep working exactly as before and can be used together with it, or you can use categories alone. Each device alerts on its own, and again after it leaves and comes back. It uses the device database (a best guess) and works with the screen on.

**Included from 0.12.0: see what devices broadcast**
- Weather and environment sensors are decoded from their adverts and shown on the Nearby row and in a Readings panel on the details sheet: temperature (°C and °F), humidity, pressure, battery. Supported formats: Govee H5074/H5075 style, RuuviTag (formats 3 and 5), SwitchBot Meter, Xiaomi thermometers running ATC or pvvx custom firmware, Eddystone TLM (battery, temperature, uptime).
- Beacons: iBeacon (UUID, major/minor, calibrated power) and Eddystone UID/URL.
- AirPods / Beats: pod and case battery percentages from the open proximity packet (which pod is left or right is unknown).
- Raw data: every advert in full (flags, TX power, services, manufacturer and service data, full bytes) with a Copy button.
- Read details: an optional, tap-only connection that reads a device's name, model, serial, firmware, battery and sensor values (standard services), and lists its services.
- Identification evidence: the "?" next to Identified now lists the exact bytes and the matching rule behind each guess.

Stock Xiaomi, Inkbird and many other sensors encrypt their data, so nothing is decoded for them unless they run open firmware. All decoders are written from public formats and unit-tested on documented examples, but none have been checked against real devices yet.

**Untested on hardware** (docs/TESTING.md P21-1 to P21-5 and P22-1): every decoder against real sensors, the connect-and-read, and battery use.
