# Teledruvw — Personal Cloud Storage on Telegram

Teledruvw turns your personal Telegram account(s) into a Google Drive-style cloud storage manager built with Kotlin, Jetpack Compose, Material 3 Neumorphism, Clean Architecture, Hilt, Room + SQLCipher, WorkManager, Media3 ExoPlayer, and TDLib.

> **Personal Use Disclaimer:** Teledruvw is strictly for personal use. Not for bulk or commercial storage — using Telegram accounts for automated, bulk, or commercial file hosting may violate Telegram's Terms of Service.

---

## Features

- **Neumorphism + Animated Water-Wave UI:** Soft elevated/recessed Material 3 Neumorphic surfaces paired with a live 3-layer animated water-wave background and ripple touch feedback.
- **Appearance & Reduce Motion:** Supports **System**, **Light**, and **Dark** themes plus a **Reduce Motion** toggle that pauses background wave animations to save battery.
- **Zero Hardcoded Secrets (In-App API Setup):** Prompts for your own `api_id` and `api_hash` on first launch and stores them locally on-device in Jetpack DataStore. No Telegram API keys are baked into the APK or source repository.
- **Full Telegram Auth Flow:** Supports Phone Number → OTP Verification Code → Optional 2FA Cloud Password.
- **Multi-Account Support:** Add, switch between, or remove multiple Telegram accounts, each with isolated TDLib directories, folder lists, local caches, and download queues.
- **Real-Time Folder Sync & Chat History:** Uses Telegram groups, channels, and Saved Messages as folders. Automatically syncs folders, fetches full chat history (documents, APKs, ZIPs, PDFs, photos, videos, audio), and listens to real-time message updates.
- **Create Folders:** Create new private Telegram groups or channels directly from the Home screen to organize your files.
- **Rich File Browser:** Switch between List and Grid views, search globally or inside folders, filter by file type (Images, Videos, Audio, Documents/APKs, Archives), sort by date/name/size, and select multiple files.
- **APK & Document Support:** Recognizes `.apk` packages (`application/vnd.android.package-archive`), PDFs, archives, and documents with manual on-tap download progress.
- **Built-In Media Viewers:** Full-screen pinch-to-zoom Image Viewer and Media3 ExoPlayer Video Player.
- **Background Transfers (WorkManager):** Uploads and downloads survive app backgrounding/kill via `HiltWorker` foreground service with parallel concurrency sliders (**1–5** simultaneous downloads/uploads, default 3).
- **Auto-Download & Data Controls:**
  - **Auto-Download Toggle** (Default: **OFF**) with per-category selection (Images, Videos, Documents).
  - **Wi-Fi Only Mode** (Default: **ON**) to pause/block downloads on cellular data.
  - **Net-Merge Hint** for combining multiple connections for faster transfers.
- **Favorites & Offline Access:** Star important files and folders for quick access and browse cached content offline.
- **Storage & Cache Management:** View live storage/cache usage and clear local file cache in one tap.
- **Security & Encryption:**
  - **Biometric App Lock** (fingerprint / face unlock on launch).
  - **SQLCipher Encrypted Local DB** protected by an `AndroidKeyStore`-wrapped 256-bit key.
- **Home Screen Widget & App Shortcuts:** Quick actions for Transfers and New Folder creation.

---

## How to Get Your Telegram `api_id` and `api_hash`

Because Teledruvw connects directly to Telegram via MTProto (TDLib) without any intermediary server or bundled developer keys, each user provides their own personal Telegram API credentials on first launch:

1. Open [https://my.telegram.org/apps](https://my.telegram.org/apps) in your browser and sign in with your Telegram phone number.
2. Enter the confirmation code sent to your Telegram app.
3. Click **API development tools** and fill out the short form (for example, App title: `Teledruvw`, Short name: `teledruvw`, Platform: `Android`).
4. Copy your numeric **App `api_id`** and 32-character **App `api_hash`**.
5. Launch **Teledruvw**, enter your **API ID** and **API Hash** on the first screen, and tap **Save & Continue** before signing in with your phone number.

> Your API credentials are saved strictly on your device in local DataStore preferences and are never uploaded or hardcoded.

---

## Tech Stack & Architecture

- **Language & UI:** Kotlin, Jetpack Compose, Material 3, Compose Navigation (type-safe `@Serializable` routes)
- **Architecture:** MVVM + Clean Architecture (`domain/`, `data/`, `presentation/`)
- **Dependency Injection:** Hilt + `HiltWorker`
- **Telegram Networking:** TDLib (`com.github.tdlibx:td:1.8.56` via JitPack — bundles `org.drinkless.tdlib` and native `.so` ABIs automatically)
- **Local Storage:** Room + SQLCipher (`net.zetetic:sqlcipher-android`) + Jetpack DataStore
- **Media & Background Work:** Coil (with video frame decoding), Media3 ExoPlayer, WorkManager (`dataSync` foreground service)
- **Min SDK:** 24 | **Target SDK:** 36

---

## Building from Source

No API keys or `.env` files are required at build time.

```bash
# Build the Debug APK
gradle :app:assembleDebug

# Run Unit Tests
gradle :app:testDebugUnitTest
```

### Automated GitHub Actions Builds

Pushes to `main` automatically run `.github/workflows/build.yml` to compile the Debug APK, run unit tests, and publish `teledruvw-debug-apk` as a downloadable workflow artifact.
