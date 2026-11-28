# FicShelf

FicShelf is an Android ebook reader and personal offline library under development. This first milestone implements Settings and the GitHub Releases updater.

## Build

Use JDK 21 and install Android SDK Platform 37.2. Run `./gradlew :app:assembleDebug :app:testDebugUnitTest`. On Windows, use `gradlew.bat`.

See [open-source foundation research](FicShelf_Open_Source_Research.md) for the planned AO3, reader and library implementation.

## GitHub Releases updates

1. Set the next stable `versionName` and a strictly higher `versionCode` in `app/build.gradle.kts`.
2. Build a universal release APK and sign it with the same signing certificate as the previously distributed build. Keep the signing key outside the repository.
3. Publish a stable GitHub release with a matching tag such as `v1.0.1` and upload the signed APK as `FicShelf.apk`. GitHub supplies the asset's SHA-256 digest in the Releases API.
4. On an older release build, open **Settings → App updates → Check for updates**. Download the update and use **Install update** to open Android's package installer.

Debug builds use a separate signing certificate. Test upgrades with two APKs signed by the same key.

The Android CLI project template includes Android Open Source Project material under the [Apache License 2.0](licenses/Apache-2.0.txt).
