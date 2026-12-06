## DeviceAlert 0.27.1

**New**
- Realtek USB Bluetooth adapters that start without firmware (the TP-Link UB500 and other RTL8761BU adapters) now work. The app sends the adapter its firmware each time it is plugged in, then scans. In 0.27.0 such an adapter answered every setup command but never reported a device.
- Settings > External Bluetooth adapter shows the adapter's raw version numbers, whether firmware was loaded, and counters for adapter events and advertising reports, so a silent adapter can be told apart from a working one with nothing nearby.
- Clear error lines: a Realtek adapter whose firmware the app does not carry, or a failed firmware transfer, now says so instead of scanning silently.

**Notes**
- The firmware file for the RTL8761BU comes from the linux-firmware project and is bundled in the app (about 44 KB). See THIRD_PARTY_NOTICES.md.
- Other Realtek chips, and Broadcom adapters that need firmware, are still not supported.

Untested on hardware: the firmware loader (see docs/EXTERNAL_ADAPTER.md, P38-1 to P38-4). Its unit tests run the real firmware file through the patch selection and the piece-by-piece download against a fake controller.
