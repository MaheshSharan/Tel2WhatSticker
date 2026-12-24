# Contributing to Tel2What

## Setup

See [For Developers](README.md#for-developers) for the tools you need. Then:

```bash
git clone https://github.com/YOUR_USERNAME/Tel2WhatSticker.git
cd Tel2WhatSticker
./gradlew installDebug
```

On Linux and macOS, run `chmod +x gradlew` first.

The debug build uses the same package name as the released app, so uninstall that first. This deletes its packs.

## Code layout

Everything is under `app/src/main/`; Kotlin code is in `java/com/maheshsharan/tel2what/`.

| Folder | What it holds |
|---|---|
| `ui/` | Screens: fragments, view models and adapters |
| `service/` | Download and conversion queue, and its foreground service |
| `engine/` | Decoders, frame timing and WebP encoding ([how it works](assets/docs/animated_pipe.md)) |
| `data/` | Room database, settings and proxy requests |
| `provider/` | Content provider that WhatsApp reads packs from |
| `update/` | In-app updater |
| `cpp/` | JNI bridge to `libwebp` |

Outside the app: `worker/` is the Telegram proxy, `docs/` is the website, and `assets/mascot/` draws the duck (`python assets/mascot/build.py` rebuilds his animations).

## Pull requests

1. Branch from `main`, and keep each pull request to one topic.
2. Run the checks that CI runs:
   ```bash
   ./gradlew detekt lintDebug testDebugUnitTest assembleDebug
   ```
3. Add a unit test when you change logic.
4. Try it on a phone, with still, animated and video stickers if you touched conversion.
5. Describe what changed and why. Add screenshots for UI changes.

## Rules

| Topic | Rule |
|---|---|
| Privacy | No analytics or tracking. User images must never leave the phone |
| Network | Only the Telegram proxy and GitHub Releases |
| Permissions | Don't add one without explaining why in the pull request |
| Kotlin | Follow the [Kotlin conventions](https://kotlinlang.org/docs/coding-conventions.html); detekt must pass |
| C++ | Free everything you allocate, and test on arm64-v8a and armeabi-v7a |
| Commits | Say what changed: "Fix memory leak in WebM decoder", not "Fix bug" |

## Bugs and ideas

Search the [issues](https://github.com/MaheshSharan/Tel2WhatSticker/issues) first, then open a new one. For a bug, include the steps, what you expected, your phone model, Android version and app version.

## Conduct

Be respectful and keep feedback constructive. Harassment, personal attacks and sharing someone's private information are not accepted.

Contributions are licensed under the MIT License.
