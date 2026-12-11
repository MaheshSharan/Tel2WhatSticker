<p align="center">
  <img src="assets/logo.png" alt="Tel2What Logo" width="120"/>
</p>

<h1 align="center">Tel2What - Telegram to WhatsApp Sticker Converter</h1>

<p align="center">Convert Telegram sticker packs and your own images into WhatsApp stickers. Fast, private, on-device conversion.</p>

---

## Key Features

- **Telegram Import**: Paste or share a `t.me/addstickers` link; convert all stickers or the first 30, stop/resume anytime, and monitor live download speed
- **Animated & Video Support**: Converts TGS (Lottie), WebM (preserving alpha transparency via custom demuxing + YUV conversion), GIF, and animated WebP at normal 1x speed
- **Native Performance**: Parallel download and conversion pipeline powered by a native `libwebp` JNI bridge
- **Multi-Batch WhatsApp Export**: Packs over 30 stickers automatically split into valid 3-30 sticker batches with per-batch Pack Name, Author, custom Tray Icon, and independent export tracking
- **Manual Upload**: Turn your own photos, PNGs, WebPs, or GIFs into WhatsApp packs using the system Photo Picker (no storage permission required)
- **My Packs & Preferences**: Manage converted packs and cache storage, set a default pack author, switch theme appearance (`Follow system` / `Light` / `Dark`), and customize batching behavior
- **WhatsApp Ready**: Validates dimensions (`512x512` / `96x96`), file sizes, frame pacing, and ContentProvider rules before export
- **Privacy & Security**: No ads, analytics, or tracking; sticker conversion runs on-device, and the Telegram bot token stays off the APK behind an ECDSA-authenticated proxy

## Quick Start

1. Download the latest APK from [Releases](https://github.com/MaheshSharan/Tel2WhatSticker/releases)
2. Install on Android 11+ (API 30)
3. Paste or share a Telegram sticker pack link (or pick local images)
4. Select stickers, customize batch details in Export Hub, and tap **Add to WhatsApp**

## Screenshots

<table>
  <tr>
    <td align="center"><b>Splash</b></td>
    <td align="center"><b>Onboarding</b></td>
    <td align="center"><b>Home</b></td>
  </tr>
  <tr>
    <td><img src="screenshots/splash.jpg" width="250"/></td>
    <td><img src="screenshots/onboarding1.jpg" width="250"/></td>
    <td><img src="screenshots/home.jpg" width="250"/></td>
  </tr>
</table>

<table>
  <tr>
    <td align="center"><b>Import</b></td>
    <td align="center"><b>Conversion</b></td>
    <td align="center"><b>Selection</b></td>
  </tr>
  <tr>
    <td><img src="screenshots/import.jpg" width="250"/></td>
    <td><img src="screenshots/conversion.jpg" width="250"/></td>
    <td><img src="screenshots/selection.jpg" width="250"/></td>
  </tr>
</table>

<table>
  <tr>
    <td align="center"><b>Tray Icon</b></td>
    <td align="center"><b>Export</b></td>
    <td align="center"><b>Manual Upload</b></td>
  </tr>
  <tr>
    <td><img src="screenshots/tray.jpg" width="250"/></td>
    <td><img src="screenshots/export.jpg" width="250"/></td>
    <td><img src="screenshots/manual.jpg" width="250"/></td>
  </tr>
</table>

## For Developers

### Prerequisites
- Android Studio (with JDK 17)
- Android SDK 36 (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 30`)
- Android NDK & CMake `3.22.1` (for the `libwebp` native bridge)
- Node.js 20+ & Wrangler CLI (optional, only needed to self-host the proxy in [`worker/`](worker/))

### Build the Android App

```bash
git clone https://github.com/MaheshSharan/Tel2WhatSticker.git
cd Tel2WhatSticker
./gradlew detekt lintDebug testDebugUnitTest assembleDebug
```

- **No bot token in the APK**: `TELEGRAM_BOT_TOKEN` is no longer configured in `local.properties`. By default, `PROXY_BASE_URL` points to the hosted proxy (`https://tel2what-proxy.maheworks.workers.dev`).
- **Optional overrides (`local.properties`)**: Copy [local.properties.example](local.properties.example) to `local.properties` (gitignored) to override `PROXY_BASE_URL` or configure release keystore credentials (`KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) for `./gradlew assembleRelease`.

### Self-Hosting the Proxy (`worker/`)

Telegram metadata and sticker file fetches are routed through a Cloudflare Worker proxy so bot credentials never ship inside client APKs:
- On first use, [`ProxyAuthManager`](app/src/main/java/com/maheshsharan/tel2what/data/network/ProxyAuthManager.kt) generates an Android Keystore ECDSA P-256 key, registers with the Worker, and receives a short-lived signed device certificate.
- Every proxy request carries ECDSA request signatures, timestamps, and single-use nonces checked against Cloudflare Rate Limiting and the [`NonceGuard`](worker/src/nonceGuard.ts) Durable Object.

To deploy your own Worker instance:

1. Install dependencies:
   ```bash
   cd worker
   npm install
   ```
2. Replace the app registration ECDSA P-256 public key (`APP_REG_PUB_SPKI` in [worker/wrangler.toml](worker/wrangler.toml)) and matching registration key in [auth_key.h](app/src/main/cpp/auth_key.h) if binding requests to your own APK builds.
3. Configure Worker secrets via Wrangler:
   ```bash
   npx wrangler secret put TELEGRAM_BOT_TOKEN
   npx wrangler secret put SERVER_CERT_SECRET
   ```
4. Test and deploy:
   ```bash
   npm test
   npx wrangler deploy
   ```
5. Point your local Android build to your Worker in `local.properties`:
   ```properties
   PROXY_BASE_URL=https://your-worker.your-subdomain.workers.dev
   ```

Technical docs: [Animated Sticker Pipeline](assets/docs/animated_pipe.md)

## Contributing

Contributions are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) for guidelines.

## License

MIT License

## Acknowledgments

- [libwebp](https://developers.google.com/speed/webp) - Google's WebP library
- [Lottie Android](https://github.com/airbnb/lottie-android) - Airbnb's animation library
- [WhatsApp Stickers](https://github.com/WhatsApp/stickers) - Official sticker implementation reference
