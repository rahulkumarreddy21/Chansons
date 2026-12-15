# Chansons

Chansons is a Kotlin Android music player project built around a local-first library and an optional licensed Jamendo catalog. It uses a dark, translucent Compose visual system inspired by the broad Liquid Glass aesthetic without Apple assets.

## Current features

- MediaStore library scan for on-device music, with Android's media permission flow. Scanned track metadata is cached in Room; the saved library appears immediately on later launches and refreshes automatically when access is available.
- Media3 ExoPlayer playback through a `MediaSessionService`, including notification, lock screen, headset controls, shuffle, repeat, seek, and queue navigation.
- Jamendo v3.0 search for tracks, artists, and albums, with artwork, duration, artist/album drill-down, loading/error states, and paged track results.
- Jamendo streaming through `/tracks/file` with `action=stream`, Media3 playback, and selectable MP3 96 kbps, MP3 VBR, OGG, and FLAC formats. Each result displays the format in the API response.
- DownloadManager downloads only when Jamendo returns `audiodownload_allowed=true`; requests use the documented `/tracks/file` endpoint with `action=download`, and DownloadManager follows the provider redirect. Format-aware file extensions, in-app byte progress, cancel/delete, retry from Search, Room metadata, and offline playback are included.
- Room storage for favorites, editable playlists (add/remove/reorder/rename), downloads, and a saved playback queue / current position / shuffle / repeat state. Restoring the queue requires the user to tap **Resume** and never starts audio automatically.
- Compose Home, Search, Library, mini-player, Now Playing, and glass-like reusable surfaces.
- Four-tab navigation for Home, Search, Library, and Playlists, with a persistent mini-player, artwork-led Now Playing view, queue access, and a dedicated Settings screen.
- Persisted System, Dark, and Light appearance modes; Midnight Purple, Ocean Blue, Emerald Green, Rose Gold, and AMOLED Black palettes; independently selectable accent colors; and a live appearance preview.
- Home sections for recently played/added tracks, favorites, playlists, albums, and artists. Library views support search, categories, sorting, refresh, and downloaded tracks.
- Android Back handling across the tab stack, library subpages, and Now Playing; root Back asks before exiting, and finishing the activity leaves the media service in control of active playback.
- The in-app logo and Android 12+ splash use the supplied **Neon Soundwave Gradient Icon.png** artwork unchanged. Launcher PNGs use a proportional square crop around its neon frame, preserving the full waveform and colors without distortion.
- Library groupings for albums, artists, and folders, plus local-library statistics.

## Stack and architecture

- Kotlin, Jetpack Compose, Material 3, Coroutines and Flow.
- MVVM-friendly separation: MediaStore and Jamendo data sources, Room DAO/database, Media3 playback service, Compose presentation.
- Media3 ExoPlayer/MediaSessionService for audio and Android DownloadManager for provider-authorized files.
- Room for durable music state, with migrations for the saved queue representation and download format metadata.
- Coil artwork requests are bounded for the Now Playing view; list rows load artwork at their measured size. Lazy lists use stable media IDs or group keys.
- DataStore stores appearance preferences. Room stores library-related user state and playback memory.
- MediaStore scans and database work use suspend/IO paths. Player access stays on the service main thread; saved state is written to Room on IO.

## Build and install

1. Install Android Studio with Android SDK Platform 35, Build Tools, and JDK 17.
2. Open this folder in Android Studio and allow Gradle sync.
3. Build the debug app with `gradlew.bat assembleDebug` or Android Studio's **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. The debug APK will be written to `app/build/outputs/apk/debug/app-debug.apk`.

A prebuilt, debug-signed APK is included at [`releases/Chansons-1.2.0-debug.apk`](releases/Chansons-1.2.0-debug.apk). It is suitable for direct installation and testing; a production release should be signed with the publisher's private release key.

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. The project pins Gradle 8.9 through the checked-in wrapper and compiles with JDK 17. The application label and splash branding are **Chansons**; the existing Android package ID remains `com.auralis.player`.

## Jamendo configuration

The project is configured with the client ID supplied for this integration (`14577359`) in the root `gradle.properties`, which Gradle exposes to the app as `BuildConfig.JAMENDO_CLIENT_ID`. Jamendo client IDs identify public API clients; the app does not use a client secret or OAuth. To override the ID for your own Jamendo application, set `JAMENDO_CLIENT_ID` in `%USERPROFILE%\.gradle\gradle.properties` or pass `-PJAMENDO_CLIENT_ID=your_client_id` to Gradle.

The provider calls Jamendo’s documented `/tracks`, `/artists`, `/albums`, and `/tracks/file` methods. Search uses the official free-text `search` field for songs and the `namesearch` fields for artists/albums. Track pages use `offset` and `limit`. Album and artist selections load tracks with the documented `album_id` / `artist_id` track filters. Playback and download actions use the official file redirect method.

The download action is hidden unless `audiodownload_allowed` is true. The file request uses the requested/returned format and Jamendo’s `/tracks/file` redirect; a stream URL is never used as a download fallback. Jamendo documents `mp31` (96 kbps), `mp32` (VBR), `ogg`, and `flac`; a specific track may not be available in every format. See the official docs for [tracks](https://developer.jamendo.com/v3.0/tracks), [artists](https://developer.jamendo.com/v3.0/artists), [albums](https://developer.jamendo.com/v3.0/albums), and [tracks/file](https://developer.jamendo.com/v3.0/tracks/file).

## Audio compatibility

Playback relies on Android platform decoders through Media3. Common MP3, AAC/M4A, FLAC, WAV, Ogg Vorbis, and Opus-in-Ogg files are supported on many Android devices, subject to OS/device decoder support. ALAC and AIFF compatibility varies. The project does not bundle FFmpeg codecs yet. Sample rate and bit depth depend on the source, Android audio path, and connected output device; Chansons does not claim bit-perfect output. USB DAC behavior depends on Android and device support.

## Limitations and validation

- API credentials are user supplied; Jamendo streaming availability and download permission vary by track and provider policy.
- Android SDK Platform 35 and Build Tools 35 are required for local builds. The current debug build compiles successfully against the installed SDK.
- Branding validation: `assembleDebug` succeeded; APK metadata reports application label `Chansons` and package ID `com.auralis.player`. The in-app logo and splash use the uploaded PNG unchanged; the launcher assets are derived proportionally from that same artwork. Launcher mask and shadow rendering can vary by device. The Android 12+ splash resources are included in the APK.
- Runtime validation for this integration covered successful debug assembly and install, Room migration on update, live track/artist/album search with artwork and permission fields, and live playback through `/tracks/file` in Media3. The MediaSession stayed in `PLAYING` when switching to Library. One explicitly permitted MP3 VBR track completed through the app’s DownloadManager request, appeared as **Ready offline**, and played with emulator Wi-Fi disabled. A query with Wi-Fi and mobile data disabled displayed Jamendo’s DNS/network error in Search. API responses for all four advertised formats were checked. Earlier checks covered the MediaStore WAV playback and background notification path.
- The test device returned a downloadable track with `audiodownload_allowed=true`; Search also rendered a `STREAM` result without a Download action when the provider denied downloads. Network and track availability vary by request and region.
- Album/artist/folder grouping and library statistics are based on scanned local files. Recently played is currently the last active track, not a full play-history report.
- A coarse emulator `dumpsys gfxinfo` sample during tab navigation recorded 44 frames, 5 janky frames (11.4%), 34 ms median and 77 ms 90th percentile. This is still janky and the small emulator sample is not representative of a phone. Android Studio CPU/memory profiling, large-library scrolling, and low-end-device validation remain outstanding. Changes in this pass reduce repeated row gradients, use stable lazy keys, bound Now Playing artwork, clean up player listeners, memoize local groupings, and keep database/file work off the main thread; they are not a claim that the lag is fully resolved.
- Bluetooth, calls/audio-focus interruptions, application-reopen restoration, and USB DAC/Hi-Res output still need real-device checks. The emulator stream/download verification used MP3 VBR; the other API formats were response-checked but not all decoded end-to-end by the emulator.
- No bit-perfect output or unsupported codec behavior is promised; both depend on Android hardware/software support.

