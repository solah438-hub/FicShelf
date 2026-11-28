# FicShelf

FicShelf is a native Android ebook reader and personal offline story library.

Open **Import from AO3**, paste a public AO3 work URL, preview the metadata, and choose **Download to Library**. FicShelf uses AO3's published HTML download link, validates the chapter count, and keeps a private EPUB that can be read offline. The Library includes favorites, collections, reading history, and EPUB or PDF export. Use **Open PDF** in the Library to view a local PDF.

FicShelf asks for confirmation when AO3 presents an adult-content prompt, then follows AO3’s link for that work. FicShelf pauses requests when AO3 rate-limits them and keeps queued downloads available to retry. If you already have an official HTML download, choose **Import an AO3 HTML file** from the import screen to add it without a network request. AO3 account sign-in takes place in your browser. Embedded media that requires a remote site is represented as alt text when available. PDF text search is available on Android 15 or later.

## Build

Use JDK 21 and install Android SDK Platform 37.2. Run `./gradlew :app:assembleDebug :app:testDebugUnitTest`. On Windows, use `gradlew.bat`.

See [open-source foundation research](FicShelf_Open_Source_Research.md) for the component selection and [licenses](licenses/) for their notices.

## GitHub Releases updates

1. Set the next stable `versionName` and a strictly higher `versionCode` in `app/build.gradle.kts`.
2. Build a universal release APK and sign it with the same signing certificate as the previously distributed build. Keep the signing key outside the repository.
3. Publish a stable GitHub release with a matching tag such as `v1.0.1` and upload the signed APK as `FicShelf.apk`. GitHub supplies the asset's SHA-256 digest in the Releases API.
4. On an older release build, open **Settings → App updates → Check for updates**. Download the update and use **Install update** to open Android's package installer.

Debug builds use a separate signing certificate. Test upgrades with two APKs signed by the same key.

The Android CLI project template includes Android Open Source Project material under the [Apache License 2.0](licenses/Apache-2.0.txt).
