# Teledruvw — Personal Cloud Storage on Telegram

> Your Telegram account, turned into your own Google Drive-style cloud storage. Beautiful, private, and yours.

[![Build](https://github.com/sakiburrahman263967/teledruvw-/actions/workflows/build.yml/badge.svg)](https://github.com/sakiburrahman263967/teledruvw-/actions)
[![Release](https://img.shields.io/github/v/release/sakiburrahman263967/teledruvw-)](https://github.com/sakiburrahman263967/teledruvw-/releases)
[![Platform](https://img.shields.io/badge/Platform-Android-green.svg)](https://github.com/sakiburrahman263967/teledruvw-/releases)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-blue.svg)](https://kotlinlang.org)

## 📥 Download

Get the latest APK from the [**Releases page**](https://github.com/sakiburrahman263967/teledruvw-/releases) and install it on your Android phone. No computer needed.

## ✨ What is Teledruvw?

Teledruvw turns your personal Telegram account into a cloud drive. Your groups, channels and Saved Messages become folders — your photos, videos, documents and APKs live there, organised and searchable, with a calm water-inspired design.

## 🌟 Features

### Beautiful by design

- Neumorphic Material 3 design with a live animated water-wave background
- Light, Dark and System themes, plus a Reduce Motion mode to save battery
- Ripple touch feedback on every tap

### Your files, your folders

- Telegram groups, channels and Saved Messages become folders, synced in real time
- Create new private groups or channels as folders, right from the Home screen
- List and Grid views, global search, filters by file type, sort by date / name / size, multi-select

### Watch, listen and read inside the app

- Full-screen image viewer with pinch-to-zoom
- Built-in video player (Media3 ExoPlayer)
- APKs, PDFs, ZIPs and documents with on-tap download progress

### Transfers that don't stop

- Background uploads and downloads that survive the app being closed
- Parallel transfers — 1 to 5 at a time (default 3)
- Auto-download per category, and Wi-Fi-only mode to save mobile data

### Private and secure

- Your `api_id` and `api_hash` are entered inside the app and stored only on your device — never in the app or in this repo
- Biometric app lock (fingerprint / face unlock)
- Encrypted local database (SQLCipher, key protected by Android KeyStore)

### And more

- Multi-account support — add, switch or remove Telegram accounts
- Favourites and offline access to cached files
- Storage and cache manager with one-tap clear
- Home screen widget and app shortcuts for Transfers and New Folder

## 🚀 Get started in 2 minutes

1. Open [my.telegram.org/apps](https://my.telegram.org/apps) and sign in with your Telegram phone number.
2. Open **API development tools**, create an app, and copy your numeric `api_id` and 32-character `api_hash`.
3. Open Teledruvw, enter them on the first screen, and tap **Save & Continue**.
4. Sign in with your phone number, the OTP code, and your 2FA cloud password if you have one.

> Your API credentials stay strictly on your device in local storage. They are never uploaded or hardcoded anywhere.

## 🛠 Tech stack

- **Language & UI:** Kotlin, Jetpack Compose, Material 3
- **Architecture:** MVVM + Clean Architecture, Hilt
- **Telegram:** TDLib via JitPack
- **Local storage:** Room + SQLCipher, Jetpack DataStore
- **Media & background work:** Coil, Media3 ExoPlayer, WorkManager
- **Min SDK:** 24 · **Target SDK:** 36

## 🔨 Build it yourself

```bash
# Build the Debug APK
gradle :app:assembleDebug

# Run unit tests
gradle :app:testDebugUnitTest
```

No API keys or `.env` files are needed at build time. Every push to `main` also builds the APK automatically with GitHub Actions and publishes it to [Releases](https://github.com/sakiburrahman263967/teledruvw-/releases).

## ⚠️ Personal use only

Teledruvw is strictly for personal use. Using Telegram accounts for bulk or commercial file hosting may violate Telegram's Terms of Service.
