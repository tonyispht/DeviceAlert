## DeviceAlert 0.8.1 (pre-release)

- **Group Apple.** One iPhone sends several kinds of packet (Nearby Info, Find My) from different random addresses, which showed as separate rows. These are now merged into one row with a "+N linked" badge when they are Apple, strong enough (-85 dBm or better), within 4 dB of each other, seen at the same time, and of different kinds. The details sheet lists the linked rows. Toggle it with Filters > Group Apple.
- This is a guess, and can merge wrongly or miss a match.

Untested on hardware: docs/TESTING.md, P16-1 and P16-2.
