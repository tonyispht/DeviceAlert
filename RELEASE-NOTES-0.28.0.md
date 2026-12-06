# DeviceAlert 0.28.0

Brings the best of the Specter terminal scanner into the app. Distances are in feet.

## New
- **Analysis screen** for any device: link-quality grade, packet ribbon, signal trace, signal and interval histograms, advertisement decoder with byte behavior colours, waterfall per receiver (phone and USB adapter) and a hex feed.
- **Distance and trend** on every device sheet: "About 6 to 22 ft" with approaching or receding arrows.
- **Radar**: everything nearby by distance (15 to 500 ft). Bluetooth has no direction, so the angle of a dot is made up and fixed. Tap a dot to lock it.
- **Guard**: learns what is normally around, then warns about newcomers, trackers and devices that follow you between places. Works while the app is open and scanning.
- **Group rotating**: devices that change address but advertise the same things count as one.
- **Watch rules** by wildcard name (`Govee_H50*`), company id and service UUID.
- **Decoders**: Inkbird, ThermoPro, Qingping, many more BTHome values (CO2, PM2.5, PM10, TVOC, wind, UV, rain, dew point) and more standard GATT values.
- **Live data**: connect and listen to notifications from a device.
- Drone and action camera Wi-Fi names in the Vehicles list.
- New achievements and profile counters; Share JSON or CSV of the nearby list.

## Changed
- Meters and m/s are now feet and mph everywhere (Locate, Remote ID, iBeacon calibration).

## Notes
- Everything up to 0.27.2 was tested on a phone. The new features in this release are untested on hardware; see docs/TESTING.md tests P37-1 to P37-22.
