# 365 Days Money Saving Challenge — Native Android Build & Verification Guide

This directory contains the complete native Android Kotlin / Jetpack Compose / Material 3 / Room / Hilt / WorkManager project for **365 Days Money Saving Challenge**.

## Build Environment Note
The AI Studio execution container runs Node.js without a Java JDK, Android SDK, or `adb` binary, so binary `.apk` assembly cannot be run inside the web sandbox. To build and run on an Android 10+ device:

1. Open the `/android` directory in **Android Studio** (Ladybug or newer) with JDK 17 configured, **or** ensure `ANDROID_HOME` and JDK 17 are installed on your machine.
2. Run unit tests for all financial, Cash Matcher, reversal audit, currency, reminder, and backup invariants:
   ```bash
   ./gradlew testDebugUnitTest
   ```
3. Assemble the installable Debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
   Output APK path: `app/build/outputs/apk/debug/app-debug.apk`
4. Install onto a connected Android 10+ phone via USB debugging:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

## GitHub Actions Release APK Pipeline
A workflow at `/.github/workflows/android-release-apk.yml` builds **only the Release APK** (`:app:assembleRelease`) on pushes to `main`, `v*` tags, or manual runs (`workflow_dispatch`), uploads `android/app/build/outputs/apk/release/*.apk` as a workflow artifact, and publishes the `.apk` directly under **GitHub Releases**.

When these 4 secrets are not configured yet, the workflow generates a temporary signing key so the resulting `app-release.apk` still installs cleanly on devices (note: upgrading between runs without persistent secrets requires uninstalling the prior build first because the signing certificate changes).
To sign with your own persistent release key, add these 4 repository secrets in GitHub (**Settings → Secrets and variables → Actions**):
- `ANDROID_KEYSTORE_BASE64`: Base64-encoded `.jks`/`.keystore` file (`base64 -w 0 release.jks`)
- `ANDROID_KEYSTORE_PASSWORD`: Keystore password
- `ANDROID_KEY_ALIAS`: Signing key alias
- `ANDROID_KEY_PASSWORD`: Signing key password

## Known Platform & OS Behavior
- **Daily Reminders**: Scheduled via `WorkManager` (`PeriodicWorkRequest` with `ExistingPeriodicWorkPolicy.UPDATE` + `BOOT_COMPLETED`/`TIMEZONE_CHANGED`/`TIME_SET` recovery and DST wall-clock realignment). Android Doze and OEM battery savers may delay background delivery; exact-to-the-second delivery is intentionally not promised.
- **Currency Locking**: Once the first payment is recorded in a challenge, its ISO 4217 currency is locked so historical savings are never silently converted. Start a new independent challenge for another currency.
