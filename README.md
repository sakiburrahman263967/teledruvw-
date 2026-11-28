# Teledruvw — Personal Cloud Storage on Telegram

> Your Telegram account, turned into your own Google Drive-style cloud storage. Beautiful, private, and yours.

[![Build](https://github.com/sakiburrahman263967/teledruvw-/actions/workflows/build.yml/badge.svg)](https://github.com/sakiburrahman263967/teledruvw-/actions)
[![Release](https://img.shields.io/github/v/release/sakiburrahman263967/teledruvw-)](https://github.com/sakiburrahman263967/teledruvw-/releases)
[![Platform](https://img.shields.io/badge/Platform-Android-green.svg)](https://github.com/sakiburrahman263967/teledruvw-/releases)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-blue.svg)](https://kotlinlang.org)

## 📥 Download

Get the latest APK from the [**Releases page**](https://github.com/sakiburrahman263967/teledruvw-/releases) and install it on your Android phone. No computer needed.

> 💡 **Tip:** grab **app-release.apk** — the R8-minified release build. Just ~44 MB, down from ~115 MB.

## ♾️ Unlimited Storage — No Limits, No Subscription

> # Store as much as you want.
>
> **🚫 No storage caps. 🚫 No subscriptions. 🚫 No premium plans. 🚫 No ads.**
>
> Your Telegram account **is** your drive — photos, videos, documents, APKs, everything. Teledruvw just makes it beautiful, fast and organised.

## ✨ What is Teledruvw?

Teledruvw turns your personal Telegram account into a cloud drive. Your groups, channels and Saved Messages become folders — your photos, videos, documents and APKs live there, organised and searchable, with a calm water-inspired design.

## 🌟 Main Features

### 📱 1. Core System & Accounts

- ☁️ **Telegram as Cloud Drive — Unlimited Storage** — use your own Telegram groups, channels and Saved Messages as cloud storage. No storage limits, no subscriptions.
- 👥 **Multi-Account Support** — add multiple Telegram accounts and switch between them in seconds.
- 🔑 **In-App API Setup** — enter your own `api_id` and `api_hash` when you first open the app. No hardcoded keys, ever.
- 🔐 **Full Login Flow** — phone number, OTP code and 2FA password, all supported.

### 🎨 2. Design & UI/UX

- 💧 **Neumorphism + Water Theme** — soft 3D neumorphic cards with a live animated water-wave background.
- 🌗 **Dark & Light Mode** — System, Light and Dark — three themes to match your mood.
- 🔋 **Reduce Motion** — turn off the water animation to save battery.

### 📁 3. Folders & File Management

- 🔄 **Real-Time Sync** — every group you are in shows up automatically as a folder.
- 🖼️ **Folder Thumbnails** — the latest photo inside a group becomes the folder cover.
- ✅ **Multi-Select Folders** — long-press to select multiple folders and archive or leave them together.
- ➕ **Create Folders** — create new private groups or channels (folders) right from the app.

### 📄 4. File Browsing & Viewer

- 📦 **Dedicated APK Section** — APK files appear in their own section at the top of a folder.
- 👉 **Swipeable Media Viewer** — tap any photo or video to open it full screen, then swipe left and right through them all.
- 🔍 **Filters & Sort** — filter by Images, Videos, Audio, Documents or Archives; sort by name, size or date.
- 🔲 **List & Grid View** — view your files as a list or as a grid.

### 📷 5. Camera & Media

- 📸 **Center Camera Button** — a camera button right in the middle of the bottom navigation bar.
- ☁️ **Zero Local Storage** — photos and videos taken with the camera upload straight to Telegram. No gallery space used — cache files are auto-deleted.

### ⬆️⬇️ 6. Transfers (Download & Upload)

- 🚀 **Parallel Downloads** — download 1 to 5 files at the same time for faster transfers.
- 🌙 **Background Transfers** — uploads and downloads keep running in the background via WorkManager, even if the app is closed.
- 📴 **Auto-Download Off** — auto-download is off by default, so your mobile data is safe.
- 📶 **Wi-Fi Only Mode** — downloads happen on Wi-Fi only. No mobile data used.

### 🔒 7. Security & Storage

- 👆 **Biometric App Lock** — fingerprint or face unlock for the app.
- 🛡️ **SQLCipher Encryption** — the local database is encrypted, so your data stays private even if the phone is compromised.
- 🧹 **Cache Management** — check cache usage and clear it in one tap.

### ⚡ 8. Performance & Optimization

- 🪶 **Ultra-Lightweight APK** — R8 minification plus arm64 and armv7-only support shrink the app from ~115 MB to just ~44 MB.
- 🤖 **Android 13 Ready** — built for modern Android with the new permission system and R8 minification, fully stable.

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

# Build the R8-minified Release APK
gradle :app:assembleRelease

# Run unit tests
gradle :app:testDebugUnitTest
```

No API keys or `.env` files are needed at build time. Every push to `main` also builds the APKs automatically with GitHub Actions and publishes them to [Releases](https://github.com/sakiburrahman263967/teledruvw-/releases).

## ⚠️ Personal use only

Teledruvw is strictly for personal use. Using Telegram accounts for bulk or commercial file hosting may violate Telegram's Terms of Service.
