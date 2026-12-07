# DeviceAlert 0.29.0

Clusters: the app now looks at the mix of devices around you and says what it suggests.

## New
- **Clusters screen** (Home > Clusters), with matches also shown at the top of Home. Each match says "Likely" or "Possible" and lists the evidence.
- **Safety and privacy:** hacking kit, police or security nearby, surveillance cameras, camera setup network close by, bare serial module close by (possible skimmer).
- **Businesses and places:** retail store, restaurant or café, office, warehouse, gym, medical or dental clinic, hotel, school, car dealer or repair shop.
- **Out and about:** drone flying, film shoot, live music, gaming meetup, cyclists or runners, campsite or RV, marina, radio hobbyists.
- **Wi-Fi networks** count as evidence too (printers, cameras, drones and so on).
- **Guard** now warns when two or more unfamiliar devices travel with you as a group.
- **NOT THIS** on any piece of evidence stops that device or network counting, for your own gear.

## How it behaves
- Safety clusters make a notification and sound. The others are shown quietly. Each has its own switch.
- Turn on **Classic Bluetooth check** on the Clusters screen for the skimmer module check. It is off to save battery.
- It works while the Home scan or monitoring is running. With the screen off, Android limits both Bluetooth and Wi-Fi scanning, so expect it to miss things.

## Notes
- These are guesses from factory names and maker codes. They can be wrong in both directions, and a quiet result does not mean nothing is there.
- Untested on a phone. See docs/TESTING.md, tests CL-1 to CL-8.
