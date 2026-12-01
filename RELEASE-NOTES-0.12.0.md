## DeviceAlert 0.12.0 (pre-release)

**See what devices broadcast**
- Weather and environment sensors are decoded from their adverts and shown on the Nearby row and in a Readings panel on the details sheet: temperature (°C and °F), humidity, pressure, battery. Supported formats: Govee H5074/H5075 style, RuuviTag (formats 3 and 5), SwitchBot Meter, Xiaomi thermometers running ATC or pvvx custom firmware, Eddystone TLM (battery, temperature, uptime).
- Beacons: iBeacon (UUID, major/minor, calibrated power) and Eddystone UID/URL.
- AirPods / Beats: pod and case battery percentages from the open proximity packet (which pod is left or right is unknown).
- Raw data: every advert in full (flags, TX power, services, manufacturer and service data, full bytes) with a Copy button.
- Read details: an optional, tap-only connection that reads a device's name, model, serial, firmware, battery and sensor values (standard services), and lists its services.
- Identification evidence: the "?" next to Identified now lists the exact bytes and the matching rule behind each guess.

Stock Xiaomi, Inkbird and many other sensors encrypt their data, so nothing is decoded for them unless they run open firmware. All decoders are written from public formats and unit-tested on documented examples, but none have been checked against real devices yet.

**Untested on hardware** (docs/TESTING.md P21-1 to P21-5): every decoder against real sensors, the connect-and-read, and battery use.
