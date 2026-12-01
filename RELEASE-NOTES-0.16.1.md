## DeviceAlert 0.16.1 (pre-release)

**New**
- "Read details" now saves what it finds. The device's own name (when it did not advertise one) and its model number (for example MacBookPro17,1) are kept on the phone and shown in the scanner list: the name as the title, the model on its own line under it.

**Fixed**
- After a device has a saved name, the two "Save for this address / name" buttons no longer get squeezed so their text is cut off. "Clear name" now sits on its own line below them and the button text can wrap.

Database upgrade 4 to 5 (one new table for model numbers). Your data is kept.

Untested on hardware: both changes (docs/TESTING.md P26-14, P26-15). Only "Read details" saves a model; the automatic background reader still reads names only.
