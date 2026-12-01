## DeviceAlert 0.11.0 (pre-release)

**Locate**
- Bigger "Last minute" signal graph with the peak marked and its dBm shown.
- Vibration pulses that follow the click rhythm (faster and stronger when closer), usable while muted.
- Smoothing with outlier rejection: single spikes are ignored, lasting changes are followed.
- Range setting: Far / Normal / Close-up.
- Compass walk: turn around slowly and see which direction has the strongest signal.
- Keep screen on can now be switched off.
- Keeps following an Apple device after its random address changes (best guess: same device type, appeared right after the old address went quiet, similar signal).

**Device categories**
- New Security and tactical category: body cameras, TASER, security cameras and doorbell cameras, hacking tools (Flipper Zero, Ubertooth, Pwnagotchi by advertised name), tactical gear, weapon optics and smart weapons. Filter by it in Nearby, or watch the whole category with one rule. Identification is by vendor and name only, so it is a best guess.
- Camera vendors (Hikvision, Dahua, Arlo, FLIR) are now typed "Security camera".

**Untested on hardware** (docs/TESTING.md P20-1 to P20-8), plus the 0.10.0 items P19-1 to P19-9.
