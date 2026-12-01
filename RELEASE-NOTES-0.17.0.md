## DeviceAlert 0.17.0 (pre-release)

**New**
- Models read automatically: the background reader now also reads the model number (for example MacBookPro17,1) from devices, not just names. Devices with no name come first, then named devices that have no model yet. Each device is only connected to once if the connection works. Apple devices and trackers are still skipped (they hide this information). The Settings switch is now "Read names and models from devices".
- Settings, "Forget saved names and models": removes everything the app read from devices. Names you typed yourself are kept. Asks first.
- Backup and restore now include the saved names and models read from devices, and your sensor alert rules. Restoring never overwrites a name or model already saved on the phone, and skips rules you already have. Older backup files still load.

Untested on hardware: all of it (docs/TESTING.md P27-1 to P27-4). Connecting to every device that has no model is more connections than before, so watch battery and whether scanning stays smooth.
