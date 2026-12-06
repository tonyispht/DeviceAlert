# Player profile and levels

A small game layer on top of the scanner: a player profile with stats, XP and levels. It can be hidden completely.
Progress keeps counting while it is hidden.

## What the player sees

- **Home:** a level card under the navigation tiles (level, title, XP bar). Tap it to open the profile.
- **Profile screen:** name, level and XP bar, stats, achievements, a short "How XP works" note, **Hide game features** and **Reset progress**.
- **Settings > Game:** the **Show game features** switch. Off hides the Home card, the profile and the level-up message.
- A short message appears when a level is reached, only while the game is visible.

## How XP is earned

| Source | XP | Daily limit |
|---|---|---|
| New device added to the collection | 5 each | first 40 a day |
| Alert (a detection saved to history) | 25 each | first 10 a day |
| Monitoring | 2 per 5 minutes | 100 a day |
| First visit of a day | 20, plus 5 per streak day (up to 6 extra steps) | once a day |

The limits exist because many phones and watches change their Bluetooth address, which would otherwise count as a new
device again and again. Devices and alerts still count in the stats past the limit; only the XP stops.

Level `n` needs `100 * (n-1) + 25 * (n-1) * (n-2)` XP in total (level 2 at 100, level 3 at 250, level 10 at 2,700).
The maximum is level 100.

## Where it lives

| File | Role |
|---|---|
| `core/GameEngine.kt` | The rules, as pure functions with no Android code. Covered by `GameEngineTest`. |
| `data/GameRepository.kt` | Stores the profile with DataStore (file `game`) and exposes it as a Flow. |
| `data/GameTracker.kt` | Listens for new devices, new history rows and the monitoring service. Started from `AppContainer`. |
| `ui/profile/ProfileScreen.kt` | The profile screen, the Home card and the Settings block. |

The tracker is started from `AppContainer`, not from a screen, so it counts with the app closed and with the game
hidden. Hiding only changes what the UI draws.

## First run

The first time the tracker starts, the profile gets a head start from what is already on the phone: the size of the
collection and the detection history, counted toward XP up to 100 devices and 20 alerts. This happens once.

## Not included yet

- The profile is not part of Backup and restore.
- It is not covered by Settings > Forget collection.
- Untested on hardware: see `docs/TESTING.md` once a section is added for it.
