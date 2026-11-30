# Releasing DeviceAlert

Status: proposal. Nothing here is set up yet and no release has been published. A release is published only after the owner approves.

## Why signing matters

Debug APKs from CI are signed with a throwaway key that changes per runner, so each one must be uninstalled before the next is installed. A release signed with one stable key installs over the previous release and keeps the app data.

## Proposal: sign in GitHub Actions with repository secrets

1. Generate a release keystore on your own computer (never in this repo, never in chat):
   `keytool -genkeypair -v -keystore devicealert-release.jks -alias devicealert -keyalg RSA -keysize 4096 -validity 10000`
2. Back the keystore up somewhere safe. If it is lost, future builds cannot update installed copies.
3. Add four repository secrets (Settings > Secrets and variables > Actions):
   - `RELEASE_KEYSTORE_BASE64` (output of `base64 -w0 devicealert-release.jks`)
   - `RELEASE_KEYSTORE_PASSWORD`
   - `RELEASE_KEY_ALIAS`
   - `RELEASE_KEY_PASSWORD`
4. A tag-triggered workflow (for example `v0.2.0`) decodes the keystore to a temporary file, builds `assembleRelease` with the signing values passed as environment variables, verifies the APK with `apksigner verify`, uploads it as a workflow artifact, and deletes the temporary keystore. The keystore and passwords are never written to the repository or logs.
5. Publishing a GitHub Release from that artifact is a separate manual step that waits for approval.

## Before the first release

- Run the hardware tests in TESTING.md and record results.
- Decide the version (versionCode and versionName in app/build.gradle.kts).
- Confirm the license of the bundled default sound (see README Credits).
- Decide whether R8 minification should be enabled for release (currently not verified).
