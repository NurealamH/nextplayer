# MXPro — HD Video & Music Player

**MXPro** is an ad-free, open-source Android video and local music player built with Kotlin, Jetpack Compose, AndroidX Media3 (ExoPlayer), and FFmpeg (`nextlib`). It pairs Media3's modern playback engine with a **pure AMOLED dark interface**, a full local **Music Player**, a **Tools** hub with **MX Share** offline Wi-Fi P2P transfers, **200% Volume Boost**, **Kids Lock**, **A-B Loop**, and granular **HW / HW+ / SW (FFmpeg)** decoder controls.

---

## Highlights & Features

### AMOLED Dark UI & Flagship Navigation
- **Pure AMOLED Black Theme**: `#000000` black background and surfaces, `#121212` / `#1C1C1C` elevated cards, crisp white typography, `#9E9E9E` muted metadata, electric cobalt blue `#2196F3` accents, and `#E53935` red `NEW` badges for recently added media.
- **3-Tab Top-Level Navigation**:
  - **Folders**: Folder-first media browser with red `NEW` video count badges, Search, List/Grid layout switcher, Quick Settings, and a floating Play button to resume the last played video.
  - **Music**: Dedicated local audio player with **Tracks**, **Albums**, **Folders**, **Playlists**, and **Favorites** tabs, live search, sorting (*Title A–Z*, *Recently Added*, *Duration*, *Artist*), *Play Next* / *Add to Queue*, shuffle & repeat modes, sleep timer (*15 / 30 / 45 / 60 min* or *End of track*), persistent mini-player bar, and Private Folder / Recycle Bin support.
  - **Tools**: Quick-access utility cards for **MX Share** (offline Wi-Fi P2P & Quick Share), **Downloads**, **Private Folder** (PIN & biometric protected vault), **Video Playlists**, **Local Network** (SMB / FTP / SFTP / WebDAV), **Recycle Bin**, and **Pick File**, plus quick toggles for **Make Videos Default**, **Custom Pop-up Play** (auto-PiP), **AMOLED Dark Theme**, and recent **Watch History**.

### Video Playback, Gestures & Audio Engine
- **Intuitive Player Gestures**:
  - **Left vertical swipe**: Smooth screen brightness adjustment with HUD indicator.
  - **Right vertical swipe**: Media volume control + **200% Volume Boost** (powered by Android `LoudnessEnhancer` up to +2000 mB).
  - **Horizontal swipe**: Frame-accurate seeking with timestamp preview.
  - **Double-tap**: Left/right 10-second rewind/forward and center play/pause with visual feedback.
  - **Pinch-to-zoom & pan**, **Long-press speed boost**, and **Aspect Ratio** switching (*Best Fit*, *Stretch*, *Crop*, *100%*).
- **Kids Lock**: Touch-lock mode featuring interactive colorful burst animations on tap and a quick-unlock control.
- **A-B Loop**: Set Point A and Point B markers directly from the bottom player controls to loop any segment.
- **Decoder Engine (`HW` / `HW+` / `SW`)**:
  - Runtime decoder selector pill in the player top bar and a dedicated **Settings -> Decoder** screen for both Video and Audio decoders (**HW (Hardware)**, **HW+ (Hardware+)**, **SW (FFmpeg Software)**, and **Auto**).
- **Audio Settings**:
  - Preferred audio language, background playback, audio focus handling, pause on headset disconnected, system volume panel toggle, **200% Volume Boost**, and **Fade on start/seek**.
- **Subtitle Engine**:
  - Supports **SRT, ASS, SSA, TTML, VTT, DVB**, embedded tracks, and external subtitle files.
  - Customizable font family, bold text, font size slider, text color presets, background box & background color presets, charset encoding, vertical drag positioning, and sync delay (`+/- ms`).
- **Built-in Crash Catcher**: Captures unhandled exceptions into an error summary screen with local log export, clipboard copy, and one-tap app restart.

---

## Supported Formats

- **Video**: H.263, H.264 AVC, H.265 HEVC (including 10-bit via software/device support), MPEG-4 SP, VP8, VP9, AV1 *(hardware support depends on device)*
- **Audio**: Vorbis, Opus, FLAC, ALAC, PCM/WAVE (μ-law, A-law), MP1, MP2, MP3, AMR (NB, WB), AAC (LC, ELD, HE, xHE), AC-3, E-AC-3, DTS, DTS-HD, TrueHD *(software decoding via Media3 FFmpeg extension)*
- **Subtitles**: SRT, SSA, ASS, TTML, VTT, DVB

---

## Architecture & Modules

MXPro follows a multi-module Clean Architecture + MVI pattern:

| Module | Responsibility |
| :--- | :--- |
| `:app` | Application entry point (`com.virtuallabs.mxpro`), Navigation 3 top-level shell, `Music` tab (`feature/music`), `Tools` hub (`feature/more`), `MX Share` (`feature/share`), and `CrashCatcher` |
| `:core:model` | Domain models, `ApplicationPreferences`, `PlayerPreferences`, `DecoderPreference`, and audio library models |
| `:core:data` | Media, video/audio playlist, vault, preferences, and playback manager repositories |
| `:core:database` | Room database (`MediaDatabase` v14), video/audio playlist DAOs, and watch history storage |
| `:core:datastore` | Proto/JSON DataStore persistence for app and player preferences |
| `:core:domain` | Use cases such as `GetAudioLibraryUseCase` and media/folder aggregation |
| `:core:media` | MediaStore video & audio scanners, file operations (copy/move/rename/trash/vault), and network clients (SMB/FTP/SFTP/WebDAV) |
| `:core:ui` | AMOLED dark theme (`Color.kt`, `Theme.kt`), `NextIcons`, shared Compose components, and string resources |
| `:core:common` | Shared utilities, permission helpers, and TV/system extensions |
| `:feature:videopicker` | Folders/Videos browser, search, multi-select operations, and Private Folder vault UI |
| `:feature:player` | Media3 ExoPlayer service, gestures, 200% `VolumeState`, `AbLoopState`, `PlayerLockedControls` (Kids Lock), PiP, and decoder recovery |
| `:feature:settings` | Appearance, Media Library, Player, Decoder, Gestures, Audio, Subtitle, General, and About screens |
| `:feature:playlist` | Video playlist management and playback integration |
| `:feature:network` | Network share discovery, connection management, and streaming |

---

## Developer Documentation & Build

### Prerequisites
- Android Studio with **Android SDK Platform 37** (`compileSdk = 37`, `targetSdk = 37`, `minSdk = 24`)
- **JDK 17+** (Gradle toolchain configured for JVM 17)

### Common Commands
```bash
# Build debug APKs
./gradlew assembleDebug

# Install debug build on a connected device or emulator
./gradlew :app:installDebug

# Run unit and Robolectric tests
./gradlew test

# Check Kotlin formatting (ktlint)
./gradlew ktlintCheck
```

### Further Reference
- [Player intent API reference](PLAYER_API.md) — `VIEW` intent extras and playback result contract
- [Runtime decoder switching](feature/player/DECODER_SWITCHING.md) — Decoder switching lifecycle and recovery notes

---

## License

MXPro is built on open-source software including **AndroidX Media3** and **NextLib** (`nextlib-media3ext`, `nextlib-mediainfo`), licensed under the **GNU General Public License v3.0 (GPLv3)**. See [LICENSE](LICENSE) for details.
