<div align="center">

# Ménure

**Native Android music streaming client for Navidrome / Subsonic servers**

[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://www.android.com/)
[![License](https://img.shields.io/badge/License-Private-lightgrey?style=for-the-badge)](#license)

</div>

---

## Table of Contents

- [Overview](#overview)
- [Features](#features)
- [Architecture](#architecture)
- [Tech Stack](#tech-stack)
- [Project Structure](#project-structure)
- [Requirements](#requirements)
- [Build & Run](#build--run)
- [Releases](#releases)
- [Security & Notes](#security--notes)
- [License](#license)

---

## Overview

**Ménure** is a native Android client for Navidrome and other Subsonic-compatible music servers. It is built with **Kotlin**, **Jetpack Compose**, **Hilt**, and **Media3/ExoPlayer**, and provides library browsing, gapless streaming playback, offline downloads, lyrics, an equalizer, and Chromecast support.

---

## Features

- **Server connection** — Sign in to any Navidrome / Subsonic server with credentials stored securely on-device.
- **Home & library browsing** — Recently added, frequently played, random albums, artists, genres, albums, and playlists backed by a local Room cache for fast startup and offline access.
- **Search** — Search songs, albums, and artists with recent search history.
- **Playback** — Background playback via a Media3 foreground service, queue management, shuffle/repeat, full-screen player, and system media controls.
- **Audio** — Built-in equalizer, configurable streaming quality, and a streaming audio cache.
- **Lyrics** — Embedded/LRC lyrics parsing and external lyrics lookup.
- **Offline downloads** — Download tracks with WorkManager for offline playback, with progress and storage management.
- **Scrobbling** — Scrobbles played tracks to the server (with pending scrobble persistence when offline).
- **Chromecast** — Cast playback to Google Cast devices.
- **Home screen widget** — Control playback from the Android home screen.
- **Artwork** — Cover art loading with Coil and a Deezer image provider fallback.
- **In-app updates** — Checks GitHub Releases for newer versions.
- **Automatic releases** — GitHub Actions builds and publishes a release APK when a `v*` tag is pushed.

---

## Architecture

```mermaid
flowchart LR
    UI["Jetpack Compose UI"] --> VM["ViewModels (StateFlow)"]
    VM --> Domain["Domain repositories & models"]
    Domain --> Repos["Repository implementations"]
    Repos --> Remote["Subsonic API (Retrofit + OkHttp)"]
    Repos --> Local["Room database (library & downloads)"]
    Repos --> Prefs["DataStore (auth, audio prefs, search history)"]
    Repos --> Player["Media3 / ExoPlayer playback service"]
    Player --> Cast["Chromecast"]
    Local --> Worker["WorkManager download worker"]
```

The app follows a clean layered structure (`data` / `domain` / `player` / `ui`) with Hilt dependency injection.

---

## Tech Stack

| Category | Libraries |
| :--- | :--- |
| **UI** | Jetpack Compose, Material 3, Material Icons Extended, Navigation Compose, Coil 3 |
| **Architecture** | Hilt, Kotlin Coroutines, StateFlow, ViewModel |
| **Networking** | Retrofit, OkHttp, kotlinx.serialization |
| **Local storage** | Room, DataStore Preferences |
| **Media** | Media3 ExoPlayer, MediaSession, Media3 Cast, MediaRouter |
| **Background work** | WorkManager, Hilt Work |
| **Testing** | JUnit, kotlinx-coroutines-test |

---

## Project Structure

```text
Menure/
├── .github/workflows/release.yml     # Builds and publishes the release APK on v* tags
├── app/
│   ├── build.gradle.kts              # App configuration & dependencies
│   └── src/main/java/com/menure/app/
│       ├── data/                     # Subsonic API, Room, DataStore, repositories, lyrics, updates
│       ├── domain/                   # Models and repository interfaces
│       ├── player/                   # Playback service, queue state, cache, equalizer, casting
│       ├── ui/                       # Compose screens, components, navigation, theme
│       ├── widget/                   # Home screen widget provider
│       ├── worker/                   # Offline track download worker
│       ├── di/                       # Hilt modules
│       └── MainActivity.kt
├── gradle/libs.versions.toml         # Version catalog
├── build.gradle.kts
└── settings.gradle.kts
```

---

## Requirements

- **Android 8.0+** (`minSdk = 26`)
- A **Navidrome** or **Subsonic-compatible** server
- **Android Studio** with Android SDK Platform 36+
- **JDK 17+** (CI builds use JDK 21)

---

## Build & Run

```bash
git clone https://github.com/Emellane/Menure.git
cd Menure
```

Open the project in Android Studio and run the `app` configuration on a device or emulator, or build from the command line:

```bash
# Debug APK
./gradlew assembleDebug

# Unit tests
./gradlew testDebugUnitTest

# Release APK
./gradlew assembleRelease
```

On Windows PowerShell, use `.\gradlew.bat` instead of `./gradlew`.

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

---

## Releases

Push a version tag to build and publish an APK automatically:

```bash
git tag v0.2.0
git push origin v0.2.0
```

The workflow runs unit tests, builds the release APK, and creates a GitHub Release with the APK attached. Releases can also be triggered manually from the **Actions** tab.

---

## Security & Notes

- The release build currently uses the debug signing configuration; configure a dedicated release keystore before distributing widely.
- Credentials and tokens are stored locally on the device via DataStore and Android Keystore-backed encryption.
- This repository does not contain server credentials or API keys.

---

## License

Private project — all rights reserved.
