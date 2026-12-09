# SP File Manager

A light, fast Android file manager — a **separate app from SP Launcher**,
so the Launcher stays light and stable. Kotlin + Jetpack Compose
(Material 3), no third-party libraries (no Coil, no Media3) — everything
uses Android's built-in APIs.

**Version:** 1.0.1 (versionCode 2) · **Package:** `com.SomdattPrajapat.SpFileManager`
**Min Android:** 8.0 (API 26) · Built to run well on Android 12 Go / low RAM.

## What's new in v1.0.1

- **Much faster folder browsing** — opening a folder reads only its direct
  children (subfolders are scanned only when you open them); file rows use
  cached metadata, and categories come from MediaStore for every kind.
- **Player controls fixed** — video/audio controls no longer hide under
  the Android navigation bar.
- **10-second skip** — double-tap left/right on video, plus
  Replay 10 / Forward 10 buttons in both players.
- **Audio sleep timer** — Off / 5 / 10 / 15 / 30 / 45 / 60 minutes with a
  visible countdown; works in the background.
- **Video lock** — lock playback so taps, gestures and the back button
  don't interrupt it.
- **Better PDF viewer** — page slider, zoom in/out buttons, sharper
  rendering (re-renders at higher resolution when zoomed), fit-to-width.
- **Better text viewer** — find in file with match highlighting and
  next/previous, word-wrap toggle, line-numbers toggle.
- **Progress for Copy / Move / Delete** — a progress bar with counts like
  "Moving… 9/10 | 90%" and the current file name.
- **English UI** throughout, with one global typography system.

## Features

- **Files browsing** — Internal Storage + SD Card, folder navigation,
  breadcrumb path, back handling. Lazy: only the opened folder's direct
  children are read.
- **Categories** — Images, Videos, Audio, Documents (PDF/Text), Downloads,
  APK Files, Large Files — from MediaStore, with a bounded filesystem
  fallback only when needed.
- **File operations** — Copy, Move (cut → open a folder → "Paste here"),
  Rename, Delete (with confirmation), Share (FileProvider), New Folder,
  multi-select (long-press), Search (recursive, on demand), Sort
  (name/date/size with direction toggle), progress dialog for
  copy/move/delete.
- **Image Viewer** — pinch zoom + pan, double-tap zoom, swipe to
  next/previous photo, details (dimensions/size/date).
- **Video Player** — framework VideoView/MediaPlayer, play/pause, seek bar,
  10s skip (buttons + double-tap), fullscreen, speed control (0.5x–2x),
  left swipe = brightness, right swipe = volume, lock mode.
  Formats like MKV depend on the phone's codecs (Media3 may come later).
- **Audio Player** — MediaPlayer, play/pause, seek, 10s skip,
  next/previous, playlist, sleep timer, **background play** with a
  foreground service + notification controls.
- **PDF Viewer** — framework PdfRenderer, page swipe, page slider,
  pinch zoom + zoom buttons, page number, go-to-page.
- **Text Viewer/Editor** — open .txt and common text files, find in file,
  word wrap and line numbers toggles, edit and save, font size +/-.
  Files over 2 MB are view-only so they can't be corrupted.
- **Cleaner (safe)** — nothing is ever deleted without asking:
  - *Empty Folder Remover* — scan, list, select, confirm, delete.
  - *Duplicate Files* — exact duplicates by size + SHA-256 hash, with
    preview; **one copy of every group is always kept** (guarded in both
    UI and code).
  - *Large Files* — 10 MB+, largest first.
  - The cleaner never touches `Android/data` or `Android/obb`.
- **Open with / Install** — unknown types get Open with / Share; tapping
  an APK offers Install (system installer).
- **Home screen** — storage usage (free/total + progress bar), category
  tiles, Internal/SD entry, Cleaner entry, About / What's New.

## Why the permission?

To see every folder, a file manager needs **All Files Access**
(`MANAGE_EXTERNAL_STORAGE`) on Android 11+ — granted only to this app,
not to the Launcher. Without it the app still opens, explains, and
Categories work with the Photos/Videos/Audio permissions, but some
folders may look empty. The app is distributed via GitHub Releases
(not the Play Store), so there is no permission-declaration process.

## Build

GitHub Actions builds it (`.github/workflows/build-apk.yml`):
push to main → JDK 21 + Gradle 9.6.0 → `assembleDebug` →
`sp-file-manager-v1.0.1.apk` release (tag `v1.0.1`) + rolling
`apk-latest` release.

Local build (with Android Studio / SDK): `gradle assembleDebug`
(compileSdk 37.2, targetSdk 37, Java 11).

## Phone-test checklist (v1.0.1)

1. Open a folder with many subfolders — the list appears quickly; opening
   a subfolder loads only that folder. Scrolling stays smooth.
2. Open each category (Images, Videos, Audio, Documents, Downloads, APK,
   Large Files) — lists load fast and look right.
3. Copy several files (include one large video) and paste elsewhere —
   progress shows "Copying… n/total | %" and reaches 100% at the end.
   Repeat with Move and with multi-Delete ("Deleting…").
4. Play a video — all controls (play, seek, skip, lock, fullscreen) are
   fully visible above the navigation bar, portrait and landscape.
5. Video: double-tap left/right = -10s/+10s with indicator; Replay 10 /
   Forward 10 buttons work; lock the video — taps and back do nothing —
   then unlock with the lock icon.
6. Play audio — controls above the navigation bar; -10s/+10s buttons;
   set a 5-minute sleep timer, leave the app, playback pauses when the
   countdown ends; cancel/change the timer and see the countdown.
7. Open a PDF — page slider jumps pages, zoom buttons and pinch zoom are
   sharp, fit-to-width at 100%, go-to-page works.
8. Open a text file — search a word, next/previous jumps between
   highlighted matches; wrap and line-number toggles work; edit + save.
9. Cleaner: delete from each tab — progress dialog shows counts/percent;
   duplicates still always keep one copy.
10. Check the whole UI is in English and text sizes look consistent.

## Planned for v1.1

ZIP create/extract, Recycle Bin, **Hide Files** (dot-files hidden +
fingerprint-protected hidden vault), Recent/Favorites, dual-pane.

## License

[PolyForm Noncommercial License 1.0.0](LICENSE) — free for personal use,
commercial use not permitted. Copyright 2026 Somdatt Prajapat.
