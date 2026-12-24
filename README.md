<p align="center">
  <img src="assets/header.png" alt="Tel2What: Telegram sticker packs, ready for WhatsApp" width="100%"/>
</p>

<p align="center">An Android app that turns Telegram sticker packs and your own images into WhatsApp stickers.</p>

<p align="center">
  <a href="https://github.com/MaheshSharan/Tel2WhatSticker/releases/latest"><b>Download the APK</b></a> ·
  <a href="CHANGELOG.md">Changelog</a> ·
  <a href="https://maheshsharan.github.io/Tel2WhatSticker/privacy-policy.html">Privacy policy</a>
</p>

## Key Features

| Feature | What it does |
|---|---|
| **Import** | Paste or share a `t.me/addstickers` link, then convert the whole pack or the first 30 |
| **Formats** | Still, animated (TGS) and video (WebM) stickers, plus your own photos, PNG, WebP and GIF |
| **Speed** | 12 downloads and up to 4 conversions at once; 34 animated stickers took 19 seconds on our test phone |
| **Large packs** | Split into WhatsApp packs of 3 to 30, each with its own name, author and icon |
| **Control** | Stop, resume and retry; conversion continues in the background |
| **Privacy** | No ads, accounts or tracking; your images are converted on the phone and never uploaded |
| **Updates** | Checks GitHub Releases and verifies the signature before installing |

## Quick Start

1. Install the [latest APK](https://github.com/MaheshSharan/Tel2WhatSticker/releases/latest) on Android 11 or later.
2. Paste a Telegram sticker pack link, or pick your own images.
3. Choose stickers and tap **Add to WhatsApp**.

## Screenshots

| Intro | Home | Import |
|:---:|:---:|:---:|
| <img src="screenshots/onboarding.jpg" alt="Intro screen with the duck on a paper plane" width="250"/> | <img src="screenshots/home.jpg" alt="Home screen" width="250"/> | <img src="screenshots/import.jpg" alt="Import screen" width="250"/> |
| **Convert** | **Add to WhatsApp** | **Create from images** |
| <img src="screenshots/conversion.jpg" alt="Conversion screen, stickers blurred" width="250"/> | <img src="screenshots/export.jpg" alt="Export screen after a pack was added" width="250"/> | <img src="screenshots/manual.jpg" alt="Create from images screen" width="250"/> |

<p align="center"><sub>Stickers are blurred in these screenshots.</sub></p>

## For Developers

| Needed | Version |
|---|---|
| JDK | 17 |
| Android SDK | 36 (minimum supported: 30) |
| NDK and CMake | CMake 3.22.1, for the `libwebp` bridge |
| Node.js | 22.18 or later, only to host your own proxy |

```bash
git clone https://github.com/MaheshSharan/Tel2WhatSticker.git
cd Tel2WhatSticker
./gradlew detekt lintDebug testDebugUnitTest assembleDebug
```

On Linux and macOS, run `chmod +x gradlew` first.

No bot token is needed. To change the defaults, copy [local.properties.example](local.properties.example) to `local.properties`:

| Setting | Purpose |
|---|---|
| `PROXY_BASE_URL` | Use your own proxy instead of the hosted one |
| `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` | Sign `./gradlew assembleRelease` |

### Host your own proxy

Telegram requests go through a Cloudflare Worker in [`worker/`](worker/), so the bot token never ships in the APK. Each install signs its requests with its own key, and the Worker limits how many it can make.

1. Set the secrets and deploy:
   ```bash
   cd worker
   npm install
   npx wrangler secret put TELEGRAM_BOT_TOKEN
   npx wrangler secret put SERVER_CERT_SECRET
   npm test
   npx wrangler deploy
   ```
2. Set `PROXY_BASE_URL` in `local.properties` to your Worker's address.
3. Optional: to stop accepting the official app, make your own P-256 key pair. Put the public key in `APP_REG_PUB_SPKI` ([wrangler.toml](worker/wrangler.toml)) and the private key in [auth_key.h](app/src/main/cpp/auth_key.h), encoded the way that file decodes it. Then deploy and build again.

## More

- [How conversion works](assets/docs/animated_pipe.md): formats, limits and quality steps
- [Contributing](CONTRIBUTING.md): setup, code layout and pull requests

MIT License. Built with [libwebp](https://developers.google.com/speed/webp) and [Lottie](https://github.com/airbnb/lottie-android), following WhatsApp's [sticker sample](https://github.com/WhatsApp/stickers).
