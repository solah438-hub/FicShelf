<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.webp" width="88" height="88" alt="">
  <h1>FicShelf</h1>
  <p>A native Android reader and offline library for stories from Archive of Our Own.</p>
  <p><a href="https://github.com/solah438-hub/FicShelf/releases/latest"><strong>Download the latest release</strong></a> · <a href="CHANGELOG.md">Changelog</a> · <a href="https://github.com/solah438-hub/FicShelf/issues">Report an issue</a></p>
  <p>Android 8.0 and later</p>
</div>

## Install and update

1. Open the [latest GitHub release](https://github.com/solah438-hub/FicShelf/releases/latest) on your Android device and download **FicShelf.apk**.
2. Open the APK and follow Android’s installation prompts. Android may ask you to allow installation from the browser or file manager you used.
3. For later releases, go to **Settings → App updates → Check for updates**, then choose **Download update** and **Install update**. Android asks you to approve installation.

**New in v1.3.0.** The **Browse** tab opens with recent public AO3 works, and **Home** puts your current story first. Settings are grouped by category. The reader's **Aa** sheet includes font size, font family, page color, and **Keep Screen On**. See the [v1.3.0 changelog](CHANGELOG.md#130---2026-11-28).

## Find and save stories

**v1.3.1 hotfix.** New EPUBs preserve horizontal rules. For a story already in your Library, open **Story actions → Check for story updates** and choose **Refresh offline copy** when AO3 has no changes. Export the story again to replace a previously exported EPUB.

| I want to… | Where to go |
| --- | --- |
| Find public AO3 stories | Open **Browse** to see recent public works automatically, or search by title, author, fandom, or tags. **Complete only** narrows the results. |
| Share a story from my browser | On an AO3 work or chapter page, choose **Share → FicShelf** to open the preview. |
| Paste an AO3 link | Open the import screen from **Home**, paste an AO3 work or chapter link, and tap **Preview story**. |
| Read a story offline in FicShelf | From the preview, select **Download to Library**. Follow its progress in **Downloads**. |
| Save an EPUB file | From the preview, select **Download EPUB**, then **Save EPUB file** and choose a destination in Android’s file picker. This leaves your Library untouched. |
| Import an HTML file I already have | Use AO3’s **Download → HTML**, then choose **Import an AO3 HTML file** on FicShelf’s import screen. This works offline. |

## Library and reader

- **Organize your shelf.** Search, filter, and sort saved stories in a list or grid. Mark favorites, create collections, and browse story metadata and chapters.
- **Pick up where you left off.** Resume at your saved position, reopen recent stories from Home, mark stories complete, and see your reading statistics.
- **Read offline.** Search inside a story, jump through the table of contents, save bookmarks, or read full screen. Set your preferred font, size, alignment, spacing, margins, brightness, and reading theme.
- **Manage downloads.** Follow queued stories, cancel or retry downloads, and check saved stories for new chapters from their details. Enable Wi-Fi-only library downloads in Settings.
- **Export and view files.** Export saved stories as EPUB or PDF from story details, and open a local PDF via **Library → Open PDF**. PDF text search requires Android 15 or later.

## AO3 access and storage

- FicShelf uses public AO3 pages and AO3’s official HTML downloads. It checks the chapter count before packaging a story for offline reading.
- If AO3 presents an adult-content prompt, FicShelf asks for confirmation before continuing with that work. For stories requiring an AO3 account, sign in through your browser. You can import AO3’s HTML download afterward.
- FicShelf honors AO3’s retry window when rate-limited. If a request fails, you can try again or continue in your browser.
- Your library files and reading progress are stored on your device. Export a copy to keep it outside FicShelf. Remote embedded media is represented by its alternative text when available.

FicShelf is an independent app. [Archive of Our Own](https://archiveofourown.org/) is a project of the Organization for Transformative Works.

## Build from source

Use **JDK 21** and install **Android SDK Platform 37.2** through the SDK Manager. Open the repository in Android Studio or run the Gradle wrapper from the project root.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

On Windows, run `gradlew.bat` with the same tasks. The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`.

FicShelf uses Kotlin and Jetpack Compose, Room for the local library, WorkManager for queued downloads, Readium for EPUB reading, and jsoup for HTML parsing. See the [component research](FicShelf_Open_Source_Research.md) and [third-party notices](licenses/).

## Release checklist

1. Choose a higher semantic version in [app/build.gradle.kts](app/build.gradle.kts). Use a patch for compatible fixes, a minor version for compatible features, and a major version for breaking changes. Set Android's `versionCode` higher than the previous public APK's code. Update the [changelog](CHANGELOG.md) and the release overview above.
2. Build a universal release APK and verify its package, `versionName`, and `versionCode`. Sign it with the same certificate as the previous release and keep the signing key outside the repository.
3. Upload the signed APK as **FicShelf.apk** to a stable GitHub release. The tag must match the APK version name with a leading `v` (for example, `v1.3.0` for `1.3.0`). Verify the size and SHA-256 digest, then publish it as the latest stable release.
4. Confirm that GitHub's latest-release API returns the new tag and APK asset. Test the in-app update from the previous official build. FicShelf checks the file size, digest, package, version, and signing certificate before offering installation.
