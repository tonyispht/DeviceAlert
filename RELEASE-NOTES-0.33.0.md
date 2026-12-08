# DeviceAlert 0.33.0

## New: Safety screen (Home, SAFETY tile)
- **Am I being tracked?** A 3 minute sweep with a plain result, the things to check, and what a sweep cannot see.
- **Followed me:** remembers what has been near you across restarts and days (up to 14 days) and scores it from time, distance, separate areas and separate days. Distance and areas need **Record location** turned on. Without it, only devices heard at two or more saved Guard places can score above Low.
- **Found a tag?** Hold the phone to it to read the web link on its NFC chip.

## New: ring unknown tags
Ring now also tries the shared anti-stalking sound command (the IETF DULT draft) and the AirTag sound command. Tags usually obey only while away from their owner. Tile and SmartTag may refuse.

## New: map replay
On a device's map, press REPLAY to step through where it was with you.

## New: app lock
Settings, App lock: a PIN, optionally fingerprint or face. Locks after 15 seconds away and hides the app from screenshots. A forgotten PIN can only be removed by clearing the app's data, so keep a backup.

## Tracker detection fixes
- Google Find Hub tags are now recognized.
- Tracker watching with the screen off now includes tracker signals.
- Guard no longer merges different trackers into one.

## Good to know
- Ringing, NFC reading and fingerprint unlock have not been tried on real hardware. Please report what works.
- Some tags change their address about once a day, so their history starts over.
- New permissions: NFC and biometrics.
