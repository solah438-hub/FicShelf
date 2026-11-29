# FicShelf

FicShelf is a local-first Android reader for EPUB, PDF, and AO3 stories. It includes an offline library, book search, reader typography and page colors, read aloud, notes, vocabulary tools, and E-Ink controls.

[Download the latest stable release](https://github.com/solah438-hub/FicShelf/releases/latest) · [Changelog](CHANGELOG.md)

## Read and import

- In the library, choose **Add → Browse and import AO3** to see recent public works or search.
- Use **Import AO3 link or HTML file** to paste a work or chapter URL or import an official AO3 HTML download. From a browser, **Share → FicShelf** opens the same preview.
- Choose **Download to Library** to convert the story to an EPUB and add it to your offline library. Choose **Download EPUB** to save an EPUB separately.
- For AO3 download progress, story updates, and standalone exports, use the tabs inside **Browse and import AO3**.
- For local EPUBs and PDFs, choose **Import files** or **Import folder** in the library.

Existing FicShelf EPUB files are copied into the new main library. The AO3 library keeps the original copies and their earlier bookmarks and reading positions. The main reader tracks its own reading positions and annotations.

## Install and update

FicShelf supports Android 8.0 and later. Install **FicShelf.apk** from the latest GitHub release. On an installed official build, go to **Settings → App updates → Check for updates**.

## Build

Open `reader-app` in Android Studio. Use JDK 21 for Gradle, provide a JDK 17 toolchain, and install Android SDK 37.2. From that directory, run

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Use `gradlew.bat` on Windows. The original root app contains the shared AO3 conversion, offline library, and updater code.

## Release checks

- Increase the Android `versionCode` and choose the semantic version in [reader-app/app/build.gradle.kts](reader-app/app/build.gradle.kts). Bump the patch for compatible fixes, the minor version for compatible features, or the major version for breaking changes.
- Sign with the same certificate as the previous official APK. Keep `com.eclipsevault.ficshelf` as the Android application ID.
- Publish **FicShelf.apk** to this repository's latest stable GitHub Release. Prefix the matching APK version name with `v` for the release tag. Verify the package name, versions, signature, and GitHub's SHA-256 digest.

## Credits and license

FicShelf incorporates the [Vayana reader by RJ Warrier](https://github.com/rjwarrier/Vayana) under GPLv3. The source, [GPLv3 license](reader-app/LICENSE), and third-party notices are included. FicShelf is independent of Archive of Our Own and the Organization for Transformative Works.
