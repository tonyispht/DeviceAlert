## DeviceAlert 0.24.0

**New**
- "This is mine" now works for every device and every alert. Open any device's sheet and choose "This is mine (no alerts unless on watch list)". From then on that device raises no alert: no tracker alert or TRACKING? badge, nothing from watched categories, type, maker or address-prefix rules, and no new-device sound.
- It still alerts if a watch-list entry names it specifically, by its own address or by its name. Use that for the one device of yours you do want to be told about.
- Your devices stay in the list with a small MINE tag. Settings > "My devices" lists them, and Remove makes one ordinary again.

**Notes**
- Marking works by address. Devices that change address regularly (AirTags and other Find My devices, many phones and watches) are only covered under their current address.
- Existing "This is mine" marks from earlier versions carry over and now silence all alerts for those devices, not only the tracker alert.

Untested on hardware: all of it (see P34-1 to P34-4 in docs/TESTING.md).
