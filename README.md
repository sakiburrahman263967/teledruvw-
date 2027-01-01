<div align="center">

# ☁️ Teledruvw

### Your Telegram account, turned into a beautiful personal cloud drive.

*Groups → folders · Files → your drive · Water-inspired neumorphic design*

[![Release](https://img.shields.io/github/v/release/sakiburrahman263967/teledruvw-?style=for-the-badge&color=1E9BD7&label=Latest)](https://github.com/sakiburrahman263967/teledruvw-/releases)
![Platform](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![TDLib](https://img.shields.io/badge/Telegram-TDLib-26A5E4?style=for-the-badge&logo=telegram&logoColor=white)
![Size](https://img.shields.io/badge/APK-~44%20MB-2EC4B6?style=for-the-badge)
[![Web App](https://img.shields.io/badge/Web%20App-Live-000000?style=for-the-badge&logo=vercel&logoColor=white)](https://teledruvw-web.vercel.app)

**[📥 Download](#-download) · [🌐 Web App](#-web-app) · [✨ Features](#-features) · [🚀 Quick start](#-get-started-in-2-minutes) · [🛠 Tech stack](#-tech-stack) · [🔨 Build](#-build-it-yourself) · [❓ FAQ](#-faq--troubleshooting)**

</div>

---

## 📥 Download

Get the latest APK from the **[Releases page](https://github.com/sakiburrahman263967/teledruvw-/releases)** and install it on your Android phone. No computer needed.

> 💡 **Tip:** grab `app-release.apk`. It is the R8-minified build, only **~44 MB** (down from ~115 MB).

> 🌐 **No install?** Use Teledruvw right in your browser: **[teledruvw-web.vercel.app](https://teledruvw-web.vercel.app)**

**Latest release — v1.0.30:** adds an inline **`Details | Chat`** side tab right inside **Contacts** plus a persistent **floating mini-chat dock** on Web so you can keep chatting while browsing folders, groups, or search. Also adds real **Video Call, Voice Call, Screen Share** (live WebRTC rooms via `meet.jit.si` with instant invite messages, browser screenshot capture & screen clip recording, camera photo capture, and file attachments) on Web and Android.

---

## 🌐 Web App

Teledruvw also runs **fully in your browser** — no install, no backend:

### 👉 [teledruvw-web.vercel.app](https://teledruvw-web.vercel.app)

Built with **React + TypeScript + Vite** and **GramJS** (Telegram MTProto over WebSocket), deployed on **Vercel** from the [`web/`](web/) folder. Your API ID, API Hash and session string stay **strictly in your browser's localStorage** and connect directly to Telegram servers.

| | Web feature |
|---|---|
| 🔑 | 4-step login: API credentials → phone → OTP → 2FA, with flood-wait countdown |
| 📁 | My Folders, All Groups, Saved Messages, Favorites |
| 🔎 | In-chat and global search with media filters |
| ⬆️⬇️ | Drag-and-drop chunked uploads, cancellable downloads with progress |
| 🎬🎵 | Fullscreen image lightbox, video player, docked audio player with playlist |
| 📇 | **Contacts** — Auto-load from local storage + **Telegram Saved Messages** backup sync (`Synced from Telegram` badge), loading/error retry states, A–Z list, favorites, search, Call/SMS/WhatsApp/Telegram actions, duplicate detection, `.vcf` import/export |
| 🎨 | Neumorphism + water-wave design, Light/Dark theme, launch update notice |

Run it locally:

```bash
cd web
npm install
npm run dev      # local development
npm run build    # production build -> web/dist
```

Deploy your own copy: import this repo on [Vercel](https://vercel.com/new), set **Root Directory** to `web`, and deploy — `vercel.json` SPA rewrites are already included.

---

## 📸 Screenshots

**Web app — folder upload in action:**

![Teledruvw web folder upload](docs/screenshots/web-folder-upload.gif)

**Android app:**

| My Folders | Settings | Storage & Updates | About |
|---|---|---|---|
| ![My Folders](docs/screenshots/android-my-folders.jpg) | ![Settings](docs/screenshots/android-settings.jpg) | ![Storage and updates](docs/screenshots/android-storage-updates.jpg) | ![About](docs/screenshots/android-about.jpg) |

---

## 💾 Free, Generous Storage

Your Telegram account **is** your drive. Photos, videos, documents, APKs, archives, everything lives in your own groups, channels and Saved Messages.

| | |
|---|---|
| 🆓 **Free** | No subscription, no premium plan, no ads in Teledruvw |
| 📦 **Per-file size** | Up to **2 GB** per file (4 GB with Telegram Premium) |
| 🗂️ **Total space** | No fixed cap set by the app. Storage is provided by Telegram |
| 🔐 **Yours** | Files stay in your own Telegram account, never on our servers |

---

## ✨ What is Teledruvw?

Teledruvw turns your personal Telegram account into a Google Drive-style cloud. Every group, channel and Saved Messages chat becomes a **folder**. Photos, videos, documents and APKs inside them are organised, searchable and previewed, all with a calm **neumorphic + water-wave** design.

---

## 🌟 Features

### 📱 Accounts & Login
| | Feature | Details |
|---|---|---|
| ☁️ | **Telegram as Cloud Drive** | Use your own groups, channels and Saved Messages as storage |
| 👥 | **Multi-Account** | Add several Telegram accounts and switch between them in seconds, each with its own folders |
| 🔑 | **In-App API Setup** | Enter your own `api_id` and `api_hash` on first launch. No hardcoded keys, ever |
| 🔐 | **Full Login Flow** | Phone number, OTP code and 2FA cloud password |
| ♻️ | **Auto-Login** | Session is saved securely. Close or kill the app and you land straight on Home, with no API keys or OTP again |
| 🚪 | **Safe Logout** | Logs out only when *you* choose to. The app never signs you out on its own |

### 🎨 Design & UI/UX
| | Feature | Details |
|---|---|---|
| 💧 | **Neumorphism + Water Theme** | Soft 3D cards with a live animated water-wave background and tap ripples |
| 🌗 | **Dark / Light / System** | Three themes to match your mood |
| 🔋 | **Reduce Motion** | Turn off the water animation to save battery |
| 📲 | **Edge-to-edge UI** | Modern Android 13+ look with the new permission system |

### 📁 Folders
| | Feature | Details |
|---|---|---|
| 🔄 | **Real-Time Sync** | Every group you are in shows up automatically. New groups, renames, new messages and unread counts update live |
| 🖼️ | **Folder Thumbnails** | The latest photo in a group becomes the folder cover |
| ➕ | **Create Folders** | Create a new private group or channel right from the app, and use it as a personal folder |
| ✅ | **Multi-Select** | Long-press folders to select many and archive or leave them together |
| 🔍 | **Folder Search** | Find any folder by name instantly |
| 🔔 | **Unread Badges** | See which groups have new activity |

### 📄 Files & Browsing
| | Feature | Details |
|---|---|---|
| 🧭 | **Filters** | All · Images · Videos · Audio · Documents · Archives. APK files live under **Documents** |
| ↕️ | **Sorting** | By name, size or date |
| 🔲 | **List & Grid View** | Switch with one tap. Grid shows image and video thumbnails |
| 🔍 | **File Search** | Search inside any folder |
| ⭐ | **Favorites** | Star **any** file from the long-press menu, in every filter and view. Also from the viewer. Saved per account, synced live, and kept after restarts |
| 🗑️ | **Delete** | Removes the file from Telegram as well |
| ♾️ | **Infinite Scroll** | Browse the full history of a folder |

### 🎬 Media Viewer & Video Player
| | Feature | Details |
|---|---|---|
| 🖼️ | **Full-Screen Image Viewer** | Pinch-to-zoom, pan, double-tap zoom |
| 👆 | **Swipe Gallery** | Swipe left and right through all photos and videos of the current folder, filter and sort |
| ▶️ | **Built-in Video Player** | AndroidX **Media3 ExoPlayer**: play/pause, seek bar, timestamps, fullscreen and rotation without restart |
| 🌊 | **Progressive Streaming** | Videos start playing while they are still downloading. Seeking jumps the download to the new position |
| ⭐ | **Star in Viewer** | Favorite the current photo or video without leaving full screen |
| 🧯 | **Smart Fallback** | Formats ExoPlayer can't play (e.g. AVI, FLV, WMV) offer **Open with another app** instead of crashing |
| 🎞️ | **Wide Format Support** | MP4, MKV, WebM, MOV, 3GP and more |

### 📷 Camera & Upload
| | Feature | Details |
|---|---|---|
| 📸 | **Center Camera Button** | Right in the middle of the bottom navigation bar |
| ☁️ | **Zero Local Storage** | Photos and videos upload straight to Telegram. No gallery space used, cache files auto-deleted |
| ⬆️ | **Multi-File Upload** | Pick many files at once, with live progress |

### ⬇️ Downloads & Transfers
| | Feature | Details |
|---|---|---|
| 🚀 | **Parallel Downloads** | 1 to 5 files at the same time |
| 📋 | **Download Queue** | Waiting files queue up. **⬇ All** queues a whole folder |
| ⏯️ | **True Pause & Resume** | Pause saves the exact byte offset. Resume continues from where it stopped, not from 0% |
| 🔁 | **Auto-Retry** | Network dropped? The task pauses itself and retries when the connection returns |
| 🌙 | **Background Transfers** | Uploads and downloads keep running via WorkManager even if the app is closed |
| 📴 | **Auto-Download Off** | Off by default, so your mobile data is safe |
| 📶 | **Wi-Fi Only Mode** | Downloads only on Wi-Fi |
| ⏸️ | **Pause All / Resume All** | Control the whole queue from the Transfers screen |

### 📇 Contacts (Android & Web)
| | Feature | Details |
|---|---|---|
| 📋 | **Contact List & Favorites** | Initial-letter avatars, A–Z sorting, favorites pinned at top, instant search by name, number, or email |
| ➕ | **Add, Edit & Delete** | Name, phone (validated), optional email/address/note, confirmation dialog before delete, duplicate phone detection |
| 📞 | **Quick Actions** | Call, SMS, WhatsApp, and Telegram buttons directly on the contact details screen |
| 📥 | **Import & Export** | Import from phone (`READ_CONTACTS` on Android), `.vcf` import/export on Web & Android |
| ☁️ | **Telegram Backup & Auto-Sync** | Save `.vcf` backup to Telegram Saved Messages; auto-restores on open with a **Synced from Telegram** indicator, loading spinner, and Retry on error (favorites preserved) |
| 💾 | **Offline Storage** | Encrypted Room/SQLite on Android, `localStorage` on Web (persists across reloads) |

### 🔒 Security & Privacy
| | Feature | Details |
|---|---|---|
| 👆 | **Biometric App Lock** | Fingerprint or face unlock |
| 🛡️ | **SQLCipher Encryption** | The local database is encrypted. The key lives in the Android Keystore |
| 🔑 | **Credentials stay on device** | Your `api_id` / `api_hash` are stored locally and are never uploaded or hardcoded |
| 🧹 | **Cache Management** | See cache usage and clear it in one tap |

### ⚡ Performance
| | Feature | Details |
|---|---|---|
| 🪶 | **Ultra-Lightweight APK** | R8 minification plus arm64 and armv7-only builds shrink the app from ~115 MB to **~44 MB** |
| 🤖 | **Android 13 Ready** | Modern permissions, stable and fully R8-tested |
| 🧠 | **Efficient Lists** | Lazy grids/lists with on-demand thumbnail loading |

---

## 🚀 Get started in 2 minutes

1. Open **[my.telegram.org/apps](https://my.telegram.org/apps)** and sign in with your Telegram phone number.
2. Open **API development tools**, create an app, and copy your numeric `api_id` and 32-character `api_hash`.
3. Open **Teledruvw**, enter them on the first screen, and tap **Save & Continue**.
4. Sign in with your phone number, the OTP code, and your 2FA cloud password if you have one.

> 🔒 Your API credentials stay **strictly on your device**. They are never uploaded or hardcoded anywhere. Never share your `api_hash` with anyone.

---

## 🛠 Tech stack

| Layer | Technology |
|---|---|
| Language & UI | Kotlin, Jetpack Compose, Material 3 |
| Architecture | MVVM + Clean Architecture, Hilt |
| Telegram | TDLib (JitPack `com.github.tdlibx:td`) |
| Local storage | Room + SQLCipher, Jetpack DataStore, Android Keystore |
| Media | Coil, Media3 ExoPlayer with a custom TDLib `DataSource` |
| Background work | WorkManager |
| SDK | Min SDK 24 · Target SDK 36 |
| Web app | React + TypeScript + Vite, GramJS (MTProto WebSocket), Vercel |

---

## 🔨 Build it yourself

```bash
# Debug APK
gradle :app:assembleDebug

# R8-minified Release APK
gradle :app:assembleRelease

# Unit tests
gradle :app:testDebugUnitTest
```

No API keys or `.env` files are needed at build time. Every push to `main` builds the APKs with GitHub Actions and publishes them to **Releases**, and Vercel redeploys the [web app](https://teledruvw-web.vercel.app) automatically.

---

## ❓ FAQ & Troubleshooting

<details>
<summary><b>I updated the app and it asked me to log in again</b></summary>

Some updates change how the local session is protected. Log in once and the session will then persist across restarts.
</details>

<details>
<summary><b>"App not installed" when updating</b></summary>

The new APK was signed with a different key than the installed one. Uninstall the old app and install the new APK.
</details>

<details>
<summary><b>A video won't play in the built-in player</b></summary>

AVI, FLV and WMV are not supported by Android's ExoPlayer. Tap **Open with another app** (e.g. VLC or MX Player).
</details>

<details>
<summary><b>Downloads are slow</b></summary>

Download speed is limited by Telegram's servers per account (Telegram Premium raises it). Teledruvw downloads several files in parallel (up to 5) to make the most of your connection. Using multiple internet links together (Wi-Fi plus mobile data) needs a separate app such as [net-merge](https://github.com/net-merge/net-merge). It helps most when several files download at once.
</details>

<details>
<summary><b>Where are my files stored?</b></summary>

In your own Telegram account, inside the group, channel or Saved Messages you chose. Teledruvw has no server of its own.
</details>

---

## 🗺️ Roadmap

- [ ] 🔐 Optional client-side encryption before upload
- [ ] 🧩 Splitting and joining files larger than 2 GB
- [ ] 🏷️ Tags and custom collections
- [x] 🌐 Web version (browser Telegram cloud drive) — live at [teledruvw-web.vercel.app](https://teledruvw-web.vercel.app)
- [x] 🎵 Built-in audio player + in-app update checker (v1.0.16)
- [x] 📇 Contacts manager with `.vcf` import/export & Telegram Saved Messages backup/restore (v1.0.17)
- [x] 🔄 Automatic Contacts loading/sync, `Synced from Telegram` indicator, loading & error retry states (v1.0.18)
- [x] 👥 Direct sync from Telegram account contacts API on Web & Android (v1.0.19)
- [ ] 🔎 Global search across all folders (Android)
- [ ] 📤 Share links and multi-file share sheet

---

## 💽 Linux SSD Drive & Backup (Rust — `teledruvw-drive/`)

Use Teledruvw like a local SSD drive on **Zorin OS / Ubuntu 24.04 (4 GB RAM)** while keeping incremental backups safely stored.

- **Lightweight Rust FUSE 3 daemon** (`teledruvw-drive/`): streaming I/O, bounded 64 KiB SHA-256 buffers, WAL SQLite cache/queue metadata, LRU disk cache (**default 2 GB**), offline queue, conflict preservation (`<stem>.conflict-YYYYMMDD-HHMMSS.<ext>`), **at least 5 versions** retained per file, chunking + resume, loopback-only status API (`127.0.0.1:47891/status`).
- **Auto-start on login:** **OFF** by default (enable only via `--autostart`).
- **Zero hardcoded secrets:** set `TELEDRUVW_API_ID` and `TELEDRUVW_API_HASH` in your shell environment.
- **Current backend note:** the Rust daemon ships with a verified `LocalMirrorBackend` for local/CI testing and an explicit non-mocking `TelegramBackendStub` for native Rust MTProto transport. Live Telegram Saved Messages incremental backup, chunking, SHA-256 verification, and last-5 version restore run right now in the **Web `Drive & Backup`** tab.

Install & start on Zorin OS / Ubuntu 24.04:

```bash
curl -fsSL https://raw.githubusercontent.com/sakiburrahman263967/teledruvw-/main/teledruvw-drive/scripts/install-zorin.sh | bash
```

Unmount & stop cleanly:

```bash
teledruvw-drive unmount && pkill -f "teledruvw-drive mount" || true
```

---

## ⚠️ Important Notes

- **Personal use only.** Using Telegram accounts for bulk or commercial file hosting may violate [Telegram's Terms of Service](https://telegram.org/tos) and can lead to account limits.
- Files in normal Telegram chats are stored on Telegram's servers and are **not** end-to-end encrypted. Keep truly sensitive files encrypted before uploading.
- Telegram offers no storage guarantee. Keep a backup of anything irreplaceable.
- Deleting a group or channel, or losing the Telegram account, also deletes the files stored in it.

---

<div align="center">

Made with 💧, Kotlin and React by **[Sakibur Rahman](https://github.com/sakiburrahman263967)**

⭐ Star the repo if Teledruvw is useful to you.

</div>
