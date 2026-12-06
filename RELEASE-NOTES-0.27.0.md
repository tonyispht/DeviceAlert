## DeviceAlert 0.27.0

**New**
- External USB Bluetooth adapter. Plug an adapter into the phone's USB port and switch it on in Settings > External Bluetooth adapter. The app scans through it as well as through the phone's own Bluetooth: it feeds the main list, the monitoring service, the collection and the new-device sound.
- The adapter hears every advertisement, so name "contains", ignore-case, address-prefix and device-rule watches also work with the screen off. It uses extended (Bluetooth 5) scanning when the adapter supports it.
- Settings shows the adapter, what it says it is, scan mode and packet count, with "Allow USB access" and "Check again" buttons. A switch keeps the phone awake while monitoring through the adapter (needed with the screen off, uses battery).

**Notes**
- Adapters that need a firmware upload (many Realtek and Broadcom models) cannot be used; the app shows why. The adapter is for scanning only, not for headphones.
- Tick "Always open DeviceAlert" in Android's dialog to keep the USB permission after unplugging.

Untested on hardware: all of it (see docs/EXTERNAL_ADAPTER.md, P37-1 to P37-10). The pure parts (HCI commands, event parsing, advertisement parsing, session setup with a fake controller) have unit tests that passed locally.
