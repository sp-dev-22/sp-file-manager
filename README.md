# SP File Manager

Ek halka, tez Android file manager — **SP Launcher se alag app**, taaki
Launcher halka aur stable rahe. Kotlin + Jetpack Compose (Material 3),
koi third-party library nahi (no Coil, no Media3) — sab Android ke
inbuilt APIs se.

**Version:** 1.0.0 (versionCode 1) · **Package:** `com.SomdattPrajapat.SpFileManager`
**Min Android:** 8.0 (API 26) · Android 12 Go / kam RAM par chalne ke hisaab se banaya gaya hai.

## Features (v1.0.0)

- **Files browsing** — Internal Storage + SD Card (jo volume mile), folder
  navigation, breadcrumb path, back handling.
- **Categories** — Images, Videos, Audio, Documents (PDF/Text), Downloads,
  APK Files, Large Files. MediaStore pehle, phir filesystem scan fallback.
- **File operations** — Copy, Move (cut → folder me jaakar "Yahan Paste
  karo"), Rename, Delete (confirm ke saath), Share (FileProvider),
  New Folder, multi-select (long-press), Search (current folder ke andar
  recursive), Sort (naam/date/size, ulta-seedha toggle).
- **Image Viewer** — pinch zoom + pan, double-tap zoom, swipe se
  agli-pichli photo, details (dimensions/size/date).
- **Video Player** — framework VideoView/MediaPlayer, play/pause, seek bar,
  fullscreen (landscape + system bars hide), speed control
  (0.5x–2x), left swipe = brightness, right swipe = volume.
  MKV jaise format phone ke codec par nirbhar hain (Media3 v1.1+ me socha jayega).
- **Audio Player** — MediaPlayer, play/pause, seek, next/previous,
  playlist, **background play** foreground service + notification
  controls (Previous / Play-Pause / Next / Stop) ke saath.
- **PDF Viewer** — framework PdfRenderer, page swipe, pinch zoom,
  page number, go-to-page.
- **Text Viewer/Editor** — .txt aur common text files kholo, edit karo,
  save karo, font size +/-. 2 MB se badi file sirf dikhegi (edit band,
  taaki file kharab na ho).
- **Cleaner (safe wala)** — bina puche kuch delete nahi hota:
  - *Empty Folder Remover* — scan, list, select, confirm, delete.
  - *Duplicate Files* — size + SHA-256 hash se pakke duplicate, preview
    ke saath; **har group ki 1 copy hamesha rakhi jati hai** (UI aur code
    dono me guard hai).
  - *Large Files* — 10 MB+ files, sabse badi pehle.
  - Cleaner `Android/data` aur `Android/obb` ko kabhi haath nahi lagata.
- **Open with / Install** — unknown type par Open with / Share; APK tap
  karne par Install ka option (system installer).
- **Home screen** — storage usage (free/total + progress bar), category
  tiles, Internal/SD entry, Cleaner entry, About / What's New.

## Permission kyun chahiye?

File manager ko saare folder dekhne ke liye Android 11+ par
**All Files Access** (`MANAGE_EXTERNAL_STORAGE`) chahiye — ye sirf isi
app ko milta hai, Launcher ko nahi. Bina iske app khulega, samjhayega,
aur Photos/Videos/Audio permission se Categories chalengi, lekin kuch
folder khaali dikh sakte hain. App GitHub Releases se milta hai
(Play Store par nahi), isliye ye permission declaration wala chakkar nahi hai.

## Build

GitHub Actions hi build karta hai (`.github/workflows/build-apk.yml`):
main par push → JDK 21 + Gradle 9.6.0 → `assembleDebug` →
`sp-file-manager-v1.0.0.apk` release (tag `v1.0.0`) + rolling
`apk-latest` release. Naye repo me `DEBUG_KEYSTORE_BASE64` secret nahi
hai, isliye pehla build throwaway debug key se sign hoga.

Local build (Android Studio / SDK ho to): `gradle assembleDebug`
(compileSdk 37.2, targetSdk 37, Java 11).

## Phone-test checklist (v1.0.0)

1. App khule, Home par storage card (free/total) aur categories dikhein.
2. Permission card aaye to "All Files Access do" → Settings se allow →
   wapas aane par card gayab, Internal Storage khule.
3. Folder ke andar jao, breadcrumb se wapas aao, back button sahi chale.
4. Long-press se multi-select → Copy → doosre folder me "Yahan Paste
   karo"; Move ke saath bhi wahi; Rename, New Folder, Delete (confirm).
5. Search: folder ke andar koi file naam se dhundho; Sort naam/date/size badlo.
6. Photo kholo — pinch zoom, swipe agli photo, details.
7. Video kholo — play/pause, seek, speed, fullscreen, left/right swipe
   brightness/volume.
8. Gaana kholo — play, Home dabakar background me chale, notification se
   pause/next; playlist se doosra gaana.
9. PDF kholo — page swipe, zoom, page number tap karke go-to-page.
10. .txt kholo — edit karke save, font bada/chhota; bina save back par warning.
11. Cleaner: Empty Folders scan → select → confirm delete; Duplicates
    scan → har group ki 1 copy rakhi dikhe → delete ke baad jagah khaali;
    Large Files list size ke order me.
12. APK file tap → Install option; unknown file tap → Open with / Share.

## Aage (v1.1 socha gaya hai)

ZIP banana/kholna, Recycle Bin, **Hide Files** (dot-files chhupana +
fingerprint wala hidden vault), Recent/Favorites, dual-pane.

## License

[PolyForm Noncommercial License 1.0.0](LICENSE) — personal use ke liye
free, commercial use mana hai. Copyright 2026 Somdatt Prajapat.
