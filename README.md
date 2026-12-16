# SP File Manager

A light, fast Android file manager — a **separate app from SP Launcher**,
so the Launcher stays light and stable. Kotlin + Jetpack Compose
(Material 3), no third-party libraries (no Coil, no Media3) — everything
uses Android's built-in APIs.

**Version:** 1.3.0 (versionCode 11) · **Package:** `com.SomdattPrajapat.SpFileManager`
**Min Android:** 8.0 (API 26) · Built to run well on Android 12 Go / low RAM.

## What's new in v1.3.0

- **Cloud folders (experiment, SAF)** — Home → "Add cloud folder"
  opens the system picker; pick a Google Drive folder (or any
  other storage app's folder) and it stays on Home with lasting
  access to exactly that folder. Browse sub-folders, open files
  in their apps, download/copy to the phone
  (`Download/SP Cloud Downloads/`), rename, delete (with
  confirmation) and create folders. No OAuth, API key or sign-in
  inside this app — the provider app (e.g. Google Drive) handles
  the account and network, so cloud files need internet and the
  Drive app installed/signed in. Google-native Docs/Sheets open
  in their apps rather than editing here. Uploading local files
  is not in this version yet. Removing a cloud folder on Home
  releases access; cloud files are never deleted by removing it.
- **Scan Cancel button fixed** — WhatsApp Cleaner and Cleaner
  scans now really stop when Cancel is tapped and show partial
  results; Cleaner gained a Cancel button too. (Root cause: the
  button cancelled the coroutine job, which discarded the partial
  result and left the UI stuck on "Scanning…".)
- **Simpler Home (sections removed)** — Recent, Apps (app
  manager/APK extraction/apps JSON export, and its
  `QUERY_ALL_PACKAGES` permission) and the APK Files category
  are gone; Home is a 4 x 3 grid (Photos, Videos, Audio,
  Documents, Downloads, Favorites, SP Player, Dual Pane,
  WhatsApp Cleaner, Cleaner, Recycle Bin, Settings). Favorites
  is its own screen now. Tapping an `.apk` file still offers
  Install, and SP Player's history/continue list is untouched.

## What's new in v1.2.0

- **Back returns to the dashboard (bug fix)** — WhatsApp Cleaner
  and Cleaner scan results now survive opening a file or going
  Home and coming back. Back from a category/tool list returns to
  the dashboard with results intact; a rescan happens only from
  the explicit Rescan/refresh button. Delete updates totals in
  place without rescanning.
- **Home 5 x 3 grid** — the Files/storage section stays alone
  full-width at the top; below it all sections sit in a 5-row x
  3-column grid ordered by usage (Photos, Videos, Audio,
  Documents, Downloads, Recent, Favorites, SP Player, Dual Pane,
  WhatsApp Cleaner, APK Files, then Cleaner, Recycle Bin, Apps
  and Settings last).
- **Dual Pane drag & drop** — long-press-drag a file/folder (or
  drag by its handle icon) into the other pane; on drop a small
  popup offers exactly two buttons, **Move** and **Copy**
  (icon + text), using the existing progress/conflict handling.
  Dragging a selected item drags the whole selection. The
  select + bottom-bar Copy/Move flow still works. No Swap button.
- **System Alert Notifications** — Settings toggle (ON by
  default). Alerts: low internal storage, Recycle Bin large or
  nearing its 30-day auto-clean, WhatsApp data over 500 MB after
  a WhatsApp scan, cleaner suggestions after a Cleaner scan, and
  app update available (GitHub latest release, checked at most
  once a day on app open, silent when offline; this is the only
  network use, hence the INTERNET permission). No background
  polling; each alert type at most once a day; tapping an alert
  opens the relevant screen.
- **WhatsApp Cleaner dashboard is list view only** — the Small
  Cards toggle was removed from the dashboard (Small Cards still
  applies to file lists and WhatsApp file lists via Settings).

## What's new in v1.1.0

- **WhatsApp Cleaner inside SP File Manager** — Home → WhatsApp
  Cleaner. Detects WhatsApp + WhatsApp Business (current
  `Android/media/...` and legacy folders, internal storage + SD
  card), scans in the background with progress and cancel, and
  shows a category dashboard with count + size: Images, Videos,
  Video Notes, Audio, Voice Notes, Documents, GIFs, Stickers,
  Sticker Packs, Backup Excluded Stickers, Profile Photos, Status
  Cache, Wallpapers, Shared Cache (`.Shared`/`.Links`),
  Thumbnails (`.Thumbs`), App Data Backups, Databases and Other
  Media. Sent files are marked, and every row shows its source
  folder. Tools: Large Files (>10 MB), Old Files (>90 days),
  Duplicate Files (SHA-256, one copy always kept), Status Cache
  and Old Chat Backups. No auto-delete ever: list, select,
  confirm, and deletion goes to the existing Recycle Bin.
  `Android/data` / `Android/obb` are never entered.
- **App Data Backups correction** — WhatsApp's `Backups/` folder
  is not chat backups; it holds encrypted extras (stickers,
  themes/wallpapers, chat settings, e.g. `.webp.crypt14`). It is
  now labelled "App Data Backups" and its files are never
  pre-selected. Real old chat backups are the dated
  `Databases/msgstore-*.db.crypt14` files; the newest backup is
  always kept and never listed.
- **Save & Share WhatsApp Data** — selected WhatsApp files can be
  Saved (copied to `Download/SP WhatsApp Saved/<Category>/`,
  originals untouched) or Shared through the system share sheet,
  so old photos/videos whose chats no longer exist can be rescued.
- **Open With** — every file row menu (file lists and WhatsApp
  Cleaner lists) now has Open With, opening the external app
  chooser.
- **Save Filters** — sort/filter choices are remembered across
  app restarts: file-list sort (field + direction) and WhatsApp
  Cleaner sort + All/Sent/Received filter.
- **Small Cards** — compact row density for file and WhatsApp
  lists, toggle in Home → Settings, the file-list ⋮ menu and the
  WhatsApp Cleaner dashboard; the choice is saved.
- **Currently Playing status in list** — the track playing (or
  paused) in SP Player is marked with a play/pause icon and
  "Playing"/"Paused" in file and WhatsApp lists.
- **Thumbnails** — WhatsApp lists now show lightweight cached
  thumbnails (images, videos, stickers and extensionless shared
  blobs), using the same bounded cache as file lists, sized for
  Small Cards density and low-RAM phones.

## What's new in v1.0.7

- **English dual-pane guide** — the dual-pane info dialog and
  destination label are now fully in English for global users.
  App UI language for public GitHub projects stays English.

## What's new in v1.0.6

- **Progress popup fix** — copy/move/delete (and APK extract / vault
  backup) progress dialogs now always hide when the work finishes.
  Late progress callbacks from a completed operation are ignored, and
  the dialog is cleared even if an operation throws.
- **Apps JSON export** — Home → Apps → download icon exports either
  the current filtered/search/sorted list or all installed apps as a
  pretty-printed JSON file through the system file picker. Includes
  name, package, version, user/system type, launchable state, APK
  size, split count, install/update dates, and APK paths.
- **Dual-pane destination blink + guide** — selecting files in one
  pane makes the other pane's current folder blink with a
  **DESTINATION — Copy/Move goes here** label; the bottom bar also
  shows `Copy/Move → folder`. The ⓘ button explains dual pane in
  simple English steps.

## What's new in v1.0.5

- **Vault backup/export + import** — inside the Vault (after
  fingerprint/PIN unlock), the upload icon exports the whole vault
  to one backup .zip through the system file picker (manifest +
  per-item metadata, so original names/paths/dates restore
  exactly); the download icon imports a backup back, renaming
  conflicts with " (1)" instead of overwriting. Export warns first:
  the backup is **NOT encrypted** (vault is hide-only) — store it
  safely. Export before uninstalling/updating, import after
  reinstalling, and vault files survive.
- **Apps (app manager)** — Home → Apps lists installed apps
  (icon, name, version, APK size, package) with search, User /
  System / All filter and sort by name / APK size / updated date.
  Actions: Open, App info (system settings), Extract APK to
  Download (split-APK apps are bundled base + splits into one
  `.apks` file, since base.apk alone would not install), Uninstall
  (user apps, system confirmation). "APK size" is base + splits
  only; app data/cache would need Usage Access, which is not
  requested. Uses `QUERY_ALL_PACKAGES` (no runtime dialog) so the
  System filter is complete; the list loads only when the screen
  opens, so launch time is unaffected.
- **Recent files + Favorite folders** — Home → Recent / Favorites.
  Every file opened in the app is remembered (50 max, stale
  entries pruned, clear/remove options; vault files are never
  recorded). Star any folder from its row menu, the folder
  screen's star button, or a dual-pane header, then jump straight
  to it. Separate from SP Player's media Favorites/Recently
  Played, which stay in the player library.
- **Dual pane** — Home → Dual pane, or a folder's ⋮ menu. Two
  folders at once: side by side in landscape / on large screens,
  stacked top/bottom in portrait. Each pane navigates and selects
  independently (long-press to select); the bottom bar copies /
  moves the active pane's selection straight to the other pane,
  plus share, delete (Recycle Bin aware), select-all and clear.
  Pane headers have parent-folder, favorite-star, new-folder and
  refresh icons. Single-pane browsing is unchanged and remains
  the default.

## What's new in v1.0.4

- **Icons instead of text** — buttons use icons wherever the icon is
  unambiguous (new-folder FAB, paste bar, cleaner delete/select,
  playlist play/new/clear, audio repeat/speed/volume/sleep with tiny
  state labels, menu leading icons, dialog title icons). Text stays
  where an icon would be unclear or risky: confirmation dialogs
  (Delete/Cancel), dialog option lists, permission choices.
- **Hide Files** — dot-files/dot-folders are hidden by default in
  browsing and search; persisted "Show hidden files" toggle in Home
  Settings (gear) and the folder ⋮ menu. Categories/cleaner keep
  skipping hidden entries as before.
- **Vault (hide-only, no encryption)** — "Move to Vault" from a
  file's menu or multi-selection hides files/folders in app-private
  internal storage, invisible to file list/categories/search/cleaner
  and other apps. Opened by a user-chosen secret trigger (long-press
  app title / triple-tap title / 5 taps on storage bar / secret
  search word) + fingerprint unlock with PIN fallback (first use
  sets a 4–6 digit PIN; changeable in Settings, which also has an
  "Open Vault" button). Inside: open files, move out to the original
  folder (recreated if needed, never overwrites), delete forever.
  Not encrypted — anyone with the unlocked phone + PIN/fingerprint
  (or root) can read vault files; uninstalling the app deletes the
  vault, so move files out first.
- **ZIP** — Compress selected files/folders to .zip (name choice,
  progress counts/percent, cancel deletes the half-written archive,
  never overwrites an existing zip). Tapping a .zip shows a contents
  preview (first 500 entries) with Extract here / New folder.
  Extraction is streamed, zip-slip safe, and never silently
  overwrites (conflicts get a " (1)" name). Framework
  `java.util.zip` only.
- **Recycle Bin** — Delete now moves items to a hidden
  `.SPFileManagerTrash` folder on the same volume (instant rename,
  SD files stay on SD) instead of deleting permanently. The delete
  dialog also offers "Delete permanently instead", and Settings can
  turn the bin off. Home → Recycle Bin lists name, original path,
  deleted date and size, with restore (original folder recreated,
  conflicts renamed, never overwritten), delete-forever, empty bin,
  total size, and auto-clean after 30 days. Binned files never show
  in categories/search/cleaner. Cleaner deletion stays permanent
  (it promises freed space) and says so in its confirm dialog.
  Uninstalling leaves `.SPFileManagerTrash` folders on shared
  storage; removing the SD card hides its bin items until it returns.

## What's new in v1.0.3

- **Extra-low Volume slider** — one Volume dialog in both players.
  Player volume 0–100% (1% steps, presets 10/25/50/100, remembered,
  default 100%) scales the player's own output, so it goes **below
  Android's lowest system volume step** — the inverse of Volume
  Boost. Works in audio, video and background/audio-only playback.
  In the video player, swiping down lowers system volume to its
  lowest step and then keeps going into extra-low player volume;
  swiping up restores player volume to 100% first, then raises
  system volume. Volume Boost (0 to +12 dB) lives in the same dialog
  in the audio player. No equalizer / bass boost.
- **Notification tap opens the right player** — tapping the audio
  notification opens the audio player; tapping the background-video
  notification opens the video player and takes playback back at the
  exact position. The notification is a modern media-style
  notification (prev / play-pause / next compact, Stop expanded,
  position/duration, sleep countdown, app small icon) with
  **no thumbnail / large icon**. Swiping it away while paused stops
  playback. The Stop ⏹️ button still stops playback and removes
  the notification.
- **PiP auto-hide** — the picture-in-picture button only appears on
  phones that actually support PiP, and Home-button PiP only engages
  where PiP is supported and allowed. Where PiP exists but is
  blocked in system settings, tapping the button opens the system
  Picture-in-picture settings for the app.
- **Duplicate controls merged** — one sleep-timer control (with
  countdown), one Volume entry per player, repeat state shown on
  the repeat button itself instead of a duplicate status line.

## What's new in v1.0.2 — SP Player

- **Resume + Continue** — video/audio positions are saved per file;
  reopening resumes where you stopped (with a Start-over chip), and
  Home → **SP Player** lists Continue Watching/Listening.
- **Video playlist** — same-folder next/previous, auto-play next, and
  **Play Next / Add to Queue** from the file list (queued files join the
  live playlist, or wait and play after the next video/song you open).
- **Repeat (Off/All/One) + Shuffle** in both players.
- **Aspect ratio** Fit / Fill-Crop / Stretch / 16:9 / 4:3 + pinch zoom.
- **Picture-in-picture** — PiP button, or press Home while a video plays.
- **Background play (audio only)** — a video's audio keeps playing with
  the screen off via the same foreground service + notification as
  audio; reopening the video takes playback back at the same position.
- **Speed** — press-and-hold for temporary 2x; fine speed 0.25x–3x.
- **Audio** — playback speed, volume boost (0 to +12 dB; no equalizer /
  bass boost), synced `.lrc` sidecar lyrics, Favorites, Recently
  Played, and custom playlists (create/add/remove/play).
- **Player settings** — double-tap seek step 5/10/15/30s, orientation
  lock (landscape), remembered brightness and speed.
- **Video info** — resolution, codec, FPS, bitrate, audio channels,
  sample rate, duration, size and path.
- **Faster launch + smarter calculation/scan rules** — first frame does
  not wait on storage/category work (async + cached), one-stat metadata,
  single-pass category counts/sizes and folder stats (on demand,
  cached), lazy level-only folder scan, aggregation scans skip
  Android/data + Android/obb, hidden dot-folders and `.nomedia` media,
  symlink-loop guard, depth/visited/result caps with honest
  "partial results" notes, and scans that actually cancel when you
  leave the screen. Normal browsing is never filtered.

## Features

- **Files browsing** — Internal Storage + SD Card, folder navigation,
  breadcrumb path, back handling. Lazy: only the opened folder's direct
  children are read.
- **Categories** — Images, Videos, Audio, Documents (PDF/Text), Downloads,
  Large Files — from MediaStore, with a bounded filesystem
  fallback only when needed.
- **Cloud folders (SAF)** — add a Google Drive / other provider
  folder from Home; browse, open, download to phone, rename,
  delete (confirmed), new folder. Access is only to folders you
  pick; no account/sign-in inside the app.
- **File operations** — Copy, Move (cut → open a folder → "Paste here"),
  Rename, Delete (with confirmation), Share (FileProvider), New Folder,
  multi-select (long-press), Search (recursive, on demand), Sort
  (name/date/size with direction toggle), progress dialog for
  copy/move/delete.
- **Image Viewer** — pinch zoom + pan, double-tap zoom, swipe to
  next/previous photo, details (dimensions/size/date).
- **SP Player (video)** — framework TextureView/MediaPlayer (no Media3),
  resume, playlist + queue, repeat/shuffle, aspect ratio + pinch zoom,
  PiP (auto-hidden where unsupported), background audio-only play,
  press-and-hold 2x, 0.25x–3x speed, extra-low Volume slider,
  configurable seek step, brightness/volume gestures, lock mode,
  video info. Formats like MKV depend on the phone's codecs.
- **SP Player (audio)** — MediaPlayer, resume, playlist + queue,
  repeat/shuffle, speed, extra-low Volume slider + volume boost,
  `.lrc` lyrics, Favorites,
  Recently Played, custom playlists, sleep timer, **background play**
  with a foreground service + media notification (tap opens the
  player; no thumbnail).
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
- **Favorite folders** — starred folders on Home.
- **Dual pane** — two folders at once with copy/move between panes;
  destination folder blinks while files are selected, with an ⓘ guide.
- **Home screen** — storage usage (free/total + progress bar), cloud
  folders, 4 x 3 section grid (Photos, Videos, Audio, Documents,
  Downloads, Favorites, SP Player, Dual Pane, WhatsApp Cleaner,
  Cleaner, Recycle Bin, Settings), About / What's New.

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
`sp-file-manager-v1.0.7.apk` release (tag `v1.0.7`) + rolling
`apk-latest` release.

Local build (with Android Studio / SDK): `gradle assembleDebug`
(compileSdk 37.2, targetSdk 37, Java 11).

## Phone-test checklist (v1.0.5)

1. Vault backup: put a file + folder in Vault, export backup to
   Download (warning dialog shows NOT encrypted), delete the vault
   items, import the backup — both back with original names/paths.
   Import the same backup again — copies renamed " (1)", nothing
   overwritten. Import a random .zip — rejected as not a vault
   backup. Export/import only reachable after unlock.
2. Apps: Home → Apps loads with icons; User/System/All counts look
   right; search by name and package; sort by size/date. Open an
   app, App info opens system settings, Extract APK lands in
   Download (split app → one .apks bundle, message says so),
   Uninstall a test app → list refreshes. System apps have no
   Uninstall option.
3. Recent/Favorites: open a photo, a PDF and a song — all appear
   in Home → Recent with opened time; tap reopens; remove one;
   clear list. Star a folder (row menu + folder star button) —
   appears in Favorites and opens; unstar removes it. Delete a
   recent file elsewhere — it disappears from Recent (pruned).
4. Dual pane: portrait = stacked panes, landscape = side by side.
   Navigate each pane independently; long-press select in one
   pane, Copy to other pane, then Move back; delete goes to
   Recycle Bin; new folder + star from pane header; back clears
   selection first, then exits. Active pane is highlighted.
5. Regression: launch speed, icons, hide files/vault unlock,
   ZIP, recycle bin, PiP auto-hide, extra-low volume,
   notification tap, Stop button, navigation insets.

## Phone-test checklist (v1.0.4)

1. Icons: new-folder FAB, paste bar (✕ / paste icons), cleaner tabs
   + delete/select icons, SP Player play-all/new/clear icons, audio
   repeat (Off/All/One under icon), speed, volume (%/+dB under icon),
   sleep (countdown under icon), resume/zoom chips, locked-player
   unlock icon. Confirm dialogs still show text. TalkBack labels.
2. Hidden files: a dot-folder (e.g. `.test`) is invisible in
   browsing/search; toggle on in folder ⋮ / Settings → it appears;
   toggle off → hidden again. Categories unchanged.
3. Vault: Settings → choose each trigger and test it (long-press
   title, triple-tap title, 5 taps on storage bar, secret search
   word). First open sets PIN; fingerprint unlock works; "Use PIN"
   fallback works; wrong PIN rejected. Move a file + a folder to
   Vault — gone from list/search/categories; open the file inside;
   move out — back in original folder; delete a vault item forever.
   Move out when a same-name file exists — restored with " (1)".
4. ZIP: compress 2 files + a folder (name choice, progress,
   cancel mid-way leaves no half zip); tap the .zip — contents
   preview; Extract here and New folder; extract again over
   existing files — copies renamed, nothing overwritten. Large
   file zip/extract stays responsive.
5. Recycle Bin: delete a file — bin dialog; Home → Recycle Bin
   shows it with path/date/size; restore; delete again + delete
   forever; empty bin; "Delete permanently instead" path; turn bin
   off in Settings → delete is permanent again. Deleted file absent
   from categories/search/cleaner while in bin. Restore when
   original folder was deleted and when a same-name file exists.
6. Regression: PiP auto-hide, extra-low volume, notification tap,
   Stop button, resume/queue/repeat/shuffle, cleaner, copy/move
   progress, navigation insets, launch speed.

## Phone-test checklist (v1.0.3)

1. PiP: on a phone without PiP the video top bar has **no** PiP
   button and pressing Home just backgrounds the app. On a PiP phone
   the button works; if PiP is blocked in system settings, tapping
   it opens the Picture-in-picture settings page.
2. Extra-low volume: set phone volume to its lowest step, open
   Volume in the audio player, slide to 50% / 25% / 10% — sound gets
   quieter than the system minimum; 100% restores normal. Reopen the
   player — the level is remembered. Same in the video player
   (⋮ → Volume), and background play keeps the level.
3. Video volume swipe: swipe down on the right side past the lowest
   system step — hint switches to "Player volume X% (extra-low)";
   swipe up restores to 100% first, then system volume rises.
4. Volume Boost still works from the same Volume dialog in audio.
5. Notification: while audio plays in background, tap the
   notification — audio player opens on the same track/position.
   Background-play a video, tap its notification — video player
   opens and picture continues at the same position. No thumbnail
   in either notification; prev/play-pause/next/Stop all work;
   swipe-away while paused stops playback.
6. Stop ⏹️ still stops playback and removes the notification.
7. Duplicates: only one sleep-timer control (shows countdown when
   on), one Volume entry, repeat button shows Off/All/One.
8. Regression: resume, queue, repeat/shuffle, aspect/zoom,
   background handoff, lyrics, favorites/playlists, seek setting,
   orientation lock, video info, launch speed, navigation insets,
   video lock.

## Phone-test checklist (v1.0.2, regression)

1. Launch speed: app opens to Home immediately; storage numbers and
   category counts appear a moment later without freezing.
2. Play a video halfway, go back, reopen it — it resumes with a
   Start-over chip; Home → SP Player shows it in Continue with progress.
3. Video next/previous + auto-play next; from a folder, Play Next /
   Add to Queue a video, then open another video — queued one plays after.
4. Repeat One/All and Shuffle in video and audio; aspect ratios +
   pinch zoom; PiP button and Home-button PiP; controls hidden in PiP.
5. Background play: start it, turn screen off — audio continues with
   notification controls; reopen the video — picture continues at the
   same position.
6. Press-and-hold video = 2x until release; speed dialog 0.25x–3x;
   seek step setting 5/15/30s changes double-tap + buttons; orientation
   lock keeps landscape; brightness/speed remembered after reopening.
7. Audio: speed, volume boost, `.lrc` lyrics highlight + tap-to-seek,
   Favorite heart, add to playlist, play playlist from SP Player.
8. Video info dialog shows resolution/codec/FPS/bitrate/channels.
9. Folder Details shows items/files/folders/total size; a huge
   category/search shows a "partial results" note instead of hanging;
   leaving Cleaner mid-scan stops the scan.
10. Regression: folder opening still lazy/fast, controls above the
    navigation bar, sleep timer, video lock, Copy/Move/Delete progress.

## Planned for later

Nothing currently — the old future-updates list was fully built by
v1.0.5. The v1.0.6 popup fix, Apps JSON export, and dual-pane
destination blink/info guide were added from the 2026-12-11 phone
test.

## License

[PolyForm Noncommercial License 1.0.0](LICENSE) — free for personal use,
commercial use not permitted. Copyright 2026 Somdatt Prajapat.
