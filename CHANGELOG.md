# Changelog

## 2.0.1 - 2026-11-29

- Fixed the library home title to show FicShelf.
- Fixed a settings chip animation that could crash when changing an Appearance choice. Added Forest, Ocean, and Plum accent palettes and grouped the Appearance settings.
- Made App updates a dedicated card in the Settings list.

## 2.0.0 - 2026-11-29

- Rebuilt FicShelf around the new reader and library, with EPUB and PDF support, E-Ink controls, read aloud, notes, and vocabulary tools.
- Added AO3 browsing, paste-link import, browser sharing, official HTML import, and standalone EPUB export to the new app.
- Added migration of saved AO3 EPUBs into the main library while keeping the previous AO3 library data available.

## 1.3.1 - 2026-11-28

- Preserved horizontal rules from AO3 in EPUBs so thematic breaks remain visible.
- Added a way to refresh the offline copy even when AO3 has no story updates.

## 1.3.0 - 2026-11-28

- Redesigned Home, Library, Downloads, story previews and details, and the EPUB and PDF reading controls.
- Moved Settings into separate category pages for appearance, reading, library, downloads, app updates, and app information.
- Made Browse a main tab that loads recent public AO3 works on first open.
- Moved the reader’s font, page color, spacing, brightness, and **Keep Screen On** controls into the **Aa** sheet.

## 1.2.0 - 2026-11-28

- Added AO3 public browsing, search, and an optional complete-works filter.
- Added **Share → FicShelf** for AO3 work and chapter links. Shared links open the story preview for import.
- Added standalone EPUB downloads from the story preview.
- Added a progress bar and percentage for APK downloads in the in-app updater, followed by a verification status.

## 1.1.0 - 2026-11-28

- Honored AO3 retry windows across previews and queued downloads.
- Added per-work adult-content confirmation and offline import of official AO3 HTML files.
- Added AO3 preview, chapter validation, background downloads, and manual story updates.
- Added an offline Library with search, filters, favorites, collections, and reading statistics.
- Added Readium EPUB reading, bookmarks, search, and persistent reading controls.
- Added EPUB and PDF exports and a dedicated PDF viewer.

## 1.0.0 - 2026-11-28

- Initialized the native Android project with Kotlin, Compose and Material 3.
- Added a manual GitHub Releases update check and APK verification in Settings.
- Recorded open-source reader, acquisition, storage and export foundation decisions.
