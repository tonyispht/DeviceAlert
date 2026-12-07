# DeviceAlert 0.31.0

## Changed
- **Guard works in the background** while monitoring is running. With the screen off Android only lets it hear the big makers (Apple, Samsung, Microsoft, Google) and your watched devices.
- **Guard learns several places** (Home, Work, Truck...). Newcomer warnings are only given at places you have taught it. It learns your places afresh after this update.
- **Tracker alerts wait for movement:** a tag has to be with you in two places. Somewhere you have not taught, or when places cannot be told apart, it still warns after 30 minutes.
- **Your own and hidden devices** no longer raise Guard alerts.

## New
- **"Why did this alert?"** Tap an alert or a History row to see the reasons, with Locate, This is mine, Not this, turn off, and Snooze.
- A third button on alert notifications: Locate, This is mine or Not this.
- **Quiet cluster matches** are kept in History.
- **Backups** now include settings, custom sounds, Guard places and cluster choices.

## Fixed
- A snooze is no longer forgotten when Android restarts the app.

## Notes
- "This is mine" works by address, so a device that changes its address needs marking again.
- A custom sound comes back from a backup only if the phone still lets the app open the file.
- Tested with unit tests, lint and a build. Not yet tested on a phone: see docs/TESTING.md, "0.31.0".
