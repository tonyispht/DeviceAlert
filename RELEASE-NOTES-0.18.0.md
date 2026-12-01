## DeviceAlert 0.18.0 (pre-release)

**New**
- Teach the app: in a device's sheet, under "What's this device?", pick the clue that recognizes this kind of device (name, service, combination of services, or broadcast data), say what it is and optionally its model, and save. Every device that matches now gets that label in the list, in filters and in "watch whole categories". Your rules come before built-in ones and are listed in Settings, where you can remove them.
- Friendly model names: a model number read from a device (for example MacBookPro17,1) now names the product ("MacBook Pro 13-inch (M1, 2020)") and sets its type (Computer, Phone, Tablet, watch), so a laptop no longer shows as just "Nearby Info". Covers Apple Mac, iPhone, iPad and Watch identifiers, Samsung SM- codes and Pixel. Some Apple revisions may be off, so the exact model number is always shown next to the name.
- New decoders: BTHome v2 sensors (battery, temperature, humidity, pressure, light, door, window, motion, switch; encrypted ones are skipped) and Matter devices waiting to be paired (discriminator, vendor and product id). Bluetooth Mesh nodes are recognized by service.
- Combined rules: a device can now be recognized by several services together (for example keyboard/mouse with battery, thermometer with battery).
- Settings, "Update device rules": downloads a newer rule list from the project's GitHub page when you tap the button, checks it (version, size, format) and uses it until the app itself has newer rules. Only the rules that name devices are replaced.

Untested on hardware: all of it (docs/TESTING.md P28-1 to P28-7). The rule download in particular has not been run against GitHub from a phone yet. Updating rules only changes anything after a newer rule list is pushed to the repository.
