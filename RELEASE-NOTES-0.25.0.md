## DeviceAlert 0.25.0

**New**
- Hide devices by name or by type. A device's sheet now has, next to "Ignore this device":
  - **Hide every device named "…"**: hides all devices with that name (advertised, or the name you gave it), whatever their address.
  - **Hide every device of type "…"**: hides all devices the app identifies as that type, for example every "Headphones / earbuds" or every "Smart TV".
- Hidden devices are left out of the scanner list and make no new-device sound, with the app open or in the background. Because these rules don't depend on the address, they also work for devices that change address regularly.
- Settings > **Hide rules** lists them; tap Show to remove one.

**Notes**
- Names match exactly, ignoring capitals and spaces at the ends. Types use the type the app worked out for each device, so a device whose type is unknown is not caught by a type rule.
- Hidden devices still appear in the collection, and watch-list alerts are not affected.
- Hide rules are not part of the backup file yet.

Untested on hardware: all of it (see P35-1 to P35-3 in docs/TESTING.md).
