## DeviceAlert 0.19.0 (pre-release)

**New**
- Device collection: every device the app sees and recognises is kept in a permanent record on your phone, not only watched ones. It stores address, first and last seen, days seen, sightings, strongest signal, names, model, type, vendor and category. Existing seen devices are carried over when you update.
- Collection screen (Home, fifth tile): search, filters (category, type, vendor, favorites, rotating groups), sorts (newest, last seen, most seen, strongest, name) and a count header. Tapping a device opens its sheet if it is nearby, otherwise a detail screen with your own name, notes, favorite and up to 60 days of sightings. Long press always opens the detail screen.
- Stats: total, new this week, by category, and a checklist of the device types you have collected out of the ones the database knows.
- Rotating addresses: devices that change address are not counted over and over. Named ones are kept after repeated sightings; unnamed recognised ones are merged into "(rotating address)" group rows; unrecognised ones are dropped.
- Settings: most devices to keep (5,000 / 20,000 / 50,000), optional forget-after age (never, 1 year, 6 months, 3 months), and Forget collection with a confirmation. Favorites are never removed. "Forget saved names and models" now also clears read names in the collection.
- Backup and restore include the collection and its day history; restoring twice changes nothing. Large backups are shared as a file instead of text.
- Export CSV from the Collection screen. The file contains device addresses and your notes.
- Everything stays on the phone and is never uploaded; screen text says so.

**Changed**
- The History "Seen" tab is replaced by the Collection screen.
- Database version 6 (migration from 5).

**Known limits**
- With the screen off, the monitoring service only sees watch-listed devices, so the rest of the collection grows only while the app is open.
- A named phone that changes address about every 15 minutes can still add one row per change.

Untested on hardware: all of it (docs/TESTING.md P29-1 to P29-15), including the upgrade from 0.18.0.
