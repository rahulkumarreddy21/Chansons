# Chansons

<p align="center">
  <img src="app/src/main/res/drawable-nodpi/chansons_logo.png" alt="Chansons neon soundwave logo" width="220">
</p>

<p align="center">A local-first Android music player with optional Jamendo discovery and streaming.</p>

## Project overview

Chansons combines device music playback with an optional Jamendo catalog. The app is built with Kotlin and Jetpack Compose, uses Media3 for playback, and stores library and playback state locally. Online discovery and downloads depend on Jamendo availability and track-specific permissions.

The launcher icon uses the purple-to-cyan gradient artwork. The app header and Android launch splash use the separate black-background waveform artwork supplied for in-app branding.

## Features

### Implemented

- Scan and cache device audio metadata from Android MediaStore.
- Play local and Jamendo tracks through Media3 ExoPlayer and a MediaSessionService.
- Background playback with media notification and lock-screen controls.
- Search Jamendo tracks, artists, and albums; browse paginated results and available metadata.
- Stream the formats Jamendo returns. Track downloads are offered only when the API reports audiodownload_allowed=true.
- Save permitted downloads for offline playback; view progress and cancel or retry downloads.
- Manage favorites, playlists, playback queue, shuffle/repeat settings, and saved playback position.
- Use Home, Search, Library, Playlists, Settings, and Now Playing screens with dark and light appearance options.

### Screenshots

Screenshots are not currently included in the repository. Replace these placeholders with captures from the final app when available.

| Home | Search | Now Playing |
| --- | --- | --- |
| Screenshot placeholder | Screenshot placeholder | Screenshot placeholder |

## Technology stack

- Kotlin, Android SDK 35, Jetpack Compose, Material 3
- Gradle 8.9 wrapper; Android Gradle Plugin 8.7.3; Kotlin 2.0.21
- AndroidX Media3 1.5.1 (ExoPlayer and MediaSessionService)
- Room 2.6.1, DataStore Preferences, Kotlin Coroutines and Flow
- Android MediaStore and DownloadManager
- Coil 2.7.0 for artwork

## Architecture

The project keeps the platform integrations and persistent data separate from the Compose UI:

- <code>app/src/main/java/com/auralis/player/MainActivity.kt</code> — Compose screens and app navigation.
- <code>data/</code> — MediaStore scanning, Room entities/DAO/database, and appearance preferences.
- <code>online/MusicProvider.kt</code> — Jamendo API implementation and provider data models.
- <code>playback/</code> — Media3 playback service and download completion handling.
- <code>app/src/main/res/</code> — app branding, launcher icons, themes, and strings.

The UI uses MVVM-friendly separation, but this project does not currently have a dedicated ViewModel for every screen. The root Gradle project is named Chansons. The Android namespace and application ID remain <code>com.auralis.player</code>; the <code>AuralisApp</code> class, <code>Theme.Auralis</code> resource names, and Room database file name <code>auralis.db</code> are retained for compatibility with existing installs and saved data.

## Download and install the APK

The repository includes a debug-signed APK at [releases/Chansons-1.2.0-debug.apk](releases/Chansons-1.2.0-debug.apk). No formal GitHub Release is currently published; use this repository APK or build from source.

This APK is signed with the Android debug key for installation and testing. It is not a production release signed with a publisher key. Download the APK, allow installation from the browser or file manager if Android asks, and install it. Builds signed with a different key cannot update one another without uninstalling the existing app first.

## Build from source

Requirements:

- Android Studio with Android SDK Platform 35 and Build Tools 35
- JDK 17

Open the repository in Android Studio and allow Gradle sync, or run the wrapper from the project root:

- Windows: <code>.\gradlew.bat assembleDebug</code>
- macOS/Linux: <code>./gradlew assembleDebug</code>

The generated APK is at <code>app/build/outputs/apk/debug/app-debug.apk</code>. The checked-in APK is debug-signed for testing. Rebuild from the current source to ensure it includes the latest branding assets.

## Jamendo API configuration

Online catalog access uses the public Jamendo API v3.0 client ID configured as <code>JAMENDO_CLIENT_ID</code> in the root <code>gradle.properties</code>. The included value is <code>14577359</code>, a public client identifier, not a client secret. No OAuth or client secret is used.

To use a different public client ID, set <code>JAMENDO_CLIENT_ID</code> in your Gradle user properties (<code>%USERPROFILE%\.gradle\gradle.properties</code> on Windows or <code>~/.gradle/gradle.properties</code> on macOS/Linux), or pass <code>-PJAMENDO_CLIENT_ID=your_client_id</code> to Gradle. Do not place secrets or private signing credentials in the repository.

The integration uses Jamendo's documented tracks, artists, albums, and tracks/file methods. Search, playback, and downloads are subject to the provider's availability, terms, and track-specific permissions. A download is offered only when audiodownload_allowed is true.

## Audio formats and quality

Jamendo may return MP3 96 kbps, MP3 VBR, OGG, or FLAC, depending on the track and request. The app uses the returned format; not every track is available in every format.

Local playback uses Android's platform decoders through Media3. Common MP3, AAC/M4A, FLAC, WAV, Ogg Vorbis, and Opus-in-Ogg files may work depending on Android version and device decoder support. ALAC and AIFF compatibility varies. No bundled FFmpeg extension is included. Output sample rate, bit depth, USB DAC behavior, and conversion depend on Android and the connected hardware. Chansons does not claim bit-perfect playback.

## Android permissions

| Permission | Purpose |
| --- | --- |
| INTERNET | Search and stream from Jamendo. |
| READ_MEDIA_AUDIO | Read the local music library on Android 13 and newer. |
| READ_EXTERNAL_STORAGE (up to Android 12) | Read the local music library on older Android versions. |
| FOREGROUND_SERVICE and FOREGROUND_SERVICE_MEDIA_PLAYBACK | Keep an active playback session running in the background. |
| POST_NOTIFICATIONS | Show playback and download notifications where required by Android. |

Android may prompt for media or notification access at runtime. Local-library scanning requires audio access. Denying it leaves local scanning unavailable, but does not change the package ID or delete previously saved app data.

## Testing status

### Verified in this repository audit

- A clean checkout resolved dependencies and completed `gradlew.bat assembleDebug --refresh-dependencies` before the branding update, then completed `gradlew.bat assembleDebug` after the in-app logo update using Gradle 8.9 and Android SDK 35.
- The checked-in APK passed ZIP integrity and signature verification and reports package ID `com.auralis.player`, version `1.2.0` (version code 5), and app label `Chansons`. It may predate the latest in-app logo update.
- The updated source completed `assembleDebug` successfully and the resulting local APK passed metadata, ZIP integrity, and signature checks. The audit did not run a full device runtime test or an automated app test suite.
- `git diff --check` passed. This audit did not run a full device runtime test or an automated app test suite.

### Earlier development runtime checks

The development notes accompanying the existing project report Jamendo search, MP3 VBR streaming, a provider-permitted MP3 VBR download and offline playback, MediaStore WAV playback, background notification playback, and a network-error state. These checks were performed during development and are not being repeated as part of the documentation and release-preparation pass.

### Still requires broader validation

- Automated unit and instrumentation coverage; the repository currently has no test source sets or CI workflow.
- Device-by-device verification of permission denial, Bluetooth/headset controls, audio-focus interruptions and calls.
- End-to-end playback of every provider format and local ALAC/AIFF content.
- High-resolution output, USB DAC behavior, and bit-perfect output.
- Performance profiling and large-library testing on a range of physical devices.

## Known limitations and future improvements

- Online playback and downloads depend on Jamendo API behavior, track availability, and licensing flags.
- Codec support depends on Android and device decoders; FFmpeg is not bundled.
- Recently played currently reflects the saved active track, not a complete listening-history report.
- The project has no automated test suite or CI workflow yet.

Potential next steps are to add automated tests and CI, capture real-device screenshots, move remaining screen orchestration into dedicated ViewModels, validate broader decoder and audio-focus behavior, and profile large libraries on physical devices.

## Security and license

The Jamendo client ID in this project is public API identification. There is no client secret, OAuth secret, signing key, or local.properties file in the project snapshot. Local Gradle state, build outputs, IDE settings, environment files, and signing material are excluded by .gitignore.

No license file is currently included.
