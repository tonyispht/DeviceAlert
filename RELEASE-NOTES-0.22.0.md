## DeviceAlert 0.22.0

**New**
- Vehicle Wi-Fi (experimental, off by default). Settings > "Find Wi-Fi networks from vehicles" adds a **Cars** tile to Home. The Cars screen scans nearby Wi-Fi networks and lists the ones that look like they come from vehicles: built-in car hotspots (Tesla, GM/OnStar, Ford, VW, Audi, Porsche, BMW/MINI, Mercedes, Toyota, Honda, Hyundai/Kia, Stellantis/Uconnect, Volvo and others), dash cams (VIOFO, 70mai, BlackVue, Thinkware, Nextbase…), wireless CarPlay / Android Auto adapters and plug-in car hotspots.
- Each network shows its name, a make and kind guess with a confidence (Strong, Likely, Possible), signal, band, hardware maker and when it was last heard. Tap a row for the address and the reason it matched. "All networks" shows every network heard, which helps spot vehicles the rules miss.
- Matching uses the network name and the maker registered for the network's hardware address (offline, from the bundled IEEE list). A network found by both clues is marked Strong; one found by its hardware maker alone is listed even when its name is hidden.

**Notes**
- Scans run only while the Cars screen is open, about every 32 seconds, which is the most Android allows a foreground app. Nothing is scanned in the background and nothing is stored.
- Needs precise location permission and location services on, as Wi-Fi scanning on Android always does, plus Wi-Fi switched on (or "Wi-Fi scanning" allowed in location settings). Two new install-time permissions: ACCESS_WIFI_STATE and CHANGE_WIFI_STATE. No network is joined.
- Matches are guesses: owners can rename their network and anyone can name one "Tesla". Only cars whose hotspot or Wi-Fi accessory is switched on can be seen.

Untested on hardware: all of it (see P32-1 to P32-5 in docs/TESTING.md).
