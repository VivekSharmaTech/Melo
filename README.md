# Music player · Melo Native

This is a separate Android project under 01 - Projects/01 - Melo/Music player. It does not replace the web app or the legacy android folder.

## Android app

Kotlin, AndroidX Media3 ExoPlayer and MediaSessionService; Android 12+ (API 31). The prototype includes a local audio picker, playback controls, a saved URI queue and eight palettes.

## Offline playback

Melo indexes local audio through MediaStore and the Android file picker. Search, Home recommendations, mood mixes and the native queue use device music. The player follows shuffle order, stops at the end unless repeat is on, and keeps crossfade. In Up next, scroll the track rows or tap Full queue. The pixel companion follows the seek handle while Queue is enabled in Companion settings.

## Video

Choose Explore → Video → Add videos. Android grants access to the files you select. Removing a video from the library leaves the original file untouched. Local playback uses a separate Media3 session so the music queue stays intact. Press Home for background audio, or Back to leave fullscreen and then close playback.

Double-tap a side to skip ten seconds. Swipe horizontally to seek, vertically on the left for screen brightness, or vertically on the right for video volume. YouTube videos use the visible web player and its own controls. Video mode searches all video categories when YouTube is enabled.

## Optional YouTube

YouTube starts off, including on upgrades. Settings → YouTube accepts a restricted Data API v3 key. Test and enable validates it with one search. The key is stored using Android Keystore encryption in the no-backup directory. Turning off YouTube removes it. In Explore select YouTube explicitly to search. Video playback uses the official visible player separately from local music. The native APK needs internet permission for this feature.

Earlier providers and retired modules are preserved in the sibling archive under Retired source.

## Build and test

Open this folder in Android Studio with JDK 17, SDK 35 and compatible Gradle 8.10.2. The Gradle 8.10.2 wrapper is included. Sync, resolve build issues, then run on an Android 12+ device or emulator.

Test local files, queue restoration, background playback and each theme. A real live preview requires a running device or emulator.
