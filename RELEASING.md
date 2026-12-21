# Releasing

## Signing

Without a store file, Gradle produces an unsigned release APK. Keep the keystore outside the checkout.
Supply credentials through user-level Gradle properties or environment variables. The GitHub workflow
uses the `release` environment. Configure its protection rules in GitHub under **Settings → Environments**.
GitHub builds the unsigned APK, runs tests and checks lint in one Gradle invocation with shared caches disabled.
After those checks and ZIP alignment pass, the workflow decodes the keystore and signs the same APK with
Android's `apksigner`. Only that step receives the passwords. Local Gradle signing still uses the settings below.

| Gradle property (`zzztimer.signing.…`) | Environment variable            | Release workflow secret                          |
|----------------------------------------|---------------------------------|--------------------------------------------------|
| `storeFile`                            | `ZZZTIMER_SIGNING_STORE_FILE`   | `ZZZTIMER_SIGNING_KEYSTORE_BASE64` (base64 file) |
| `storePassword`                        | `ZZZTIMER_SIGNING_STORE_PASSWORD` | `ZZZTIMER_SIGNING_STORE_PASSWORD`              |
| `keyAlias`                             | `ZZZTIMER_SIGNING_KEY_ALIAS`    | `ZZZTIMER_SIGNING_KEY_ALIAS`                     |
| `keyPassword`                          | `ZZZTIMER_SIGNING_KEY_PASSWORD` | `ZZZTIMER_SIGNING_KEY_PASSWORD`                  |

Keep an offline backup of the original signing key. Updates must use the existing signing identity.
The workflow checks the certificate against `SIGNING_CERT_SHA256`. The same public fingerprint appears
in the [download verification instructions](README.md#verifying-a-download).

## Publishing a release

1. Bump the version components in `app/build.gradle.kts`. Run `./gradlew --quiet :app:printVersion`
   to get the version name and code. Both must advance for a new public release.
2. Write the store and GitHub notes in `fastlane/metadata/android/en-US/changelogs/<version code>.txt`.
   Keep the current file. Before removing the previous one, compare it with the copy in its published tag
   using `git diff vX.Y.Z -- fastlane/metadata/android/en-US/changelogs/<previous code>.txt`.
3. Run the [local checks](README.md#checking-a-change) and review the notes with the version change.
   After merging, run [Release](.github/workflows/release.yml) on `main` in GitHub Actions.
   Alternatively, push the matching `vX.Y.Z` tag for a commit on `main`. Use only one trigger.
4. The workflow checks the tag and notes, tests, lints, builds, signs and verifies the APK, then publishes
   the APK, checksum and provenance attestation. A manual run creates the tag at publication.
   Verify the published download and check that the release notes match the store text.
