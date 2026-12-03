## DeviceAlert 0.20.0

**Changed**
- "Read details" (the info icon on a device in the main list) no longer adds the values it reads to that device's row. When the read finishes, the device info sheet opens with the values, the same way Locate opens its own screen. If a read fails, the reason still shows on the row.

**Release**
- This is a main (not pre-release) release, built and signed by GitHub Actions with a new release key, so the in-app updater offers it to everyone.
- Because the signing key is new, a copy installed from an earlier release or CI build must be uninstalled once before this one installs (export the watch list first). Updates after this one install over it.

Untested on hardware: all of it.
