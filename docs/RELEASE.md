# Releasing DeviceAlert

Releases are built and signed by the **Release** workflow (`.github/workflows/release.yml`) from a signing key kept in repository secrets. The in-app updater only installs an APK signed with the same key as the installed app, so the key must stay the same from release to release.

## One-time setup: new signing key

The earlier release key was generated outside the repository and is not available to the workflow, so a new key is needed. A copy installed from an earlier release or CI build was signed with a different key and must be uninstalled once before the first release signed with the new key (export the watch list first). After that, updates install over the app and keep its data.

1. Create the key on your own device or computer (in Termux: `pkg install openjdk-17`, then `bash tools/make-signing-key.sh`). The script prints the four secret values. Keep the `.jks` file and the values somewhere safe: if the key is lost, installed copies can no longer be updated.
2. In the repository: Settings > Secrets and variables > Actions > New repository secret. Add:
   - `RELEASE_KEYSTORE_BASE64`
   - `RELEASE_KEYSTORE_PASSWORD`
   - `RELEASE_KEY_ALIAS`
   - `RELEASE_KEY_PASSWORD`

The keystore is never written to the repository; the workflow decodes it to a temporary file, signs, verifies the APK with `apksigner`, and deletes the file.

## Making a release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and add `RELEASE-NOTES-<versionName>.md` (used as the release text).
2. Actions > Release > Run workflow. Leave "pre-release" off for a main release. The in-app updater skips pre-releases unless the user turned them on in the update screen.
3. The workflow runs the unit tests, builds the signed APK, verifies it, and creates the release `v<versionName>` with the APK attached. It stops if that tag already exists.

## Notes

- CI debug APKs (the `CI` workflow) use a throwaway debug key and cannot update a release install.
- R8 minification is off because it has not been tested on a device.
- Keep the hardware tests in `docs/TESTING.md` up to date before calling a release final.
