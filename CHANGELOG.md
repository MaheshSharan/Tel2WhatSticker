# Changelog

All notable changes to Tel2What - Telegram to WhatsApp Sticker Converter will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.2.2] - 2026-12-24

### Fixed
- WhatsApp rejected a whole animated pack when one of its stickers doesn't move. Those stickers now work, and packs converted earlier are repaired when you export them.
- Telegram packs that mix still and animated stickers: still ones are now saved as still stickers, within WhatsApp's 100 KB limit.
- GIFs and animated WebPs with very long frames could run past WhatsApp's 10-second limit.
- Conversion: the percentage, the sticker count and the notification now count the same stickers, the title changes when conversion finishes or stops, and "Time remaining: 0:00" no longer shows while it works.
- Home: the waving duck's hand is no longer cut off.
- Choose stickers: stickers no longer show through the tick.
- Create from images: "Clear" looks disabled when there is nothing to clear.
- Export: the "Pack added" message no longer covers the Done button, and a pack that isn't split starts with the same icon as on Home.

## [1.2.1] - 2026-12-24

### Added
- **Meet the duck**: an animated mascot drawn for this app. He guides you through a redesigned intro, leans on the import card on Home, runs along the progress bar of the conversion card, and celebrates when a pack is added. He stays still if you turn system animations off.
- **Conversion card on Home**: leave a running conversion and tap the card to get back to it. Starting a second pack now asks before stopping the first.
- **Retry failed stickers**: the conversion screen counts stickers that failed and lets you try them again.

### Changed
- **Much faster conversion**: a pack of 34 animated stickers went from about 2 minutes to 19 seconds on our test phone. Phones with 8 cores and 6 GB+ RAM convert 4 animated stickers at once.
- **Faster downloads**: 12 stickers download at a time (was 6) without waiting for conversion, and our proxy now runs close to Telegram's servers.
- **Clearer progress**: the speed shown is your real network speed, followed by "Downloaded, now converting" once every download has ended.
- **Create from images**: images that can't be converted are marked, and you are told when some were skipped.
- **Easier to use**: large text no longer cuts off buttons, TalkBack names stickers and switches, and small buttons are easier to tap.
- **Cleaner look**: matching titles, clearer outlines, green dialogs with a red Delete, a light splash in light mode, and more columns on wide screens.
- Supports devices with 16 KB memory pages.
- The privacy policy now describes the proxy, the random ID each install uses and the update check.

### Fixed
- Crash when rotating the phone, resizing the app or switching dark mode, which also stopped a running conversion.
- Export: pack names, authors and icons are kept when you go back, scroll or leave the screen, and "Added" is saved even if Android closes the app while WhatsApp is open.
- Import: the pack you found stays on screen after rotating.
- Tray icon: choosing a second custom image now shows it in the preview.
- Large packs: stickers no longer fail when the proxy is busy; the app waits and tries again.
- Stop button: stays aligned while it says "Stopping…", and leftover downloads are deleted after stopping.
- Update check: if GitHub turns a check down, the app waits six hours instead of asking on every launch.

## [1.2.0] - 2026-12-11

### Added
- **Telegram proxy**: packs are fetched through a Cloudflare Worker, so the bot token is no longer in the APK.
- **Large packs**: choose more than 30 stickers and they are split into WhatsApp packs of 3 to 30, each with its own name, author and icon.
- **Convert all** or **First 30** for large packs, with live download speed.
- **In-app updates** from GitHub Releases, checked against the file's hash and the app's signature.
- **Settings**: default author, light or dark theme, auto-pick stickers not yet exported, and first 30 as the main choice.
- **More formats**: transparent WebM stickers, plus your own GIFs and animated WebPs through Android's photo picker.
- Share a `t.me/addstickers` link straight to the app.
- New **My Packs** cards and a darker theme.

### Changed
- Animated stickers start at 20 fps and best quality, and step down only to fit 500 KB. Long animations are cut at about 10 seconds instead of sped up.
- Still stickers try lossless WebP first.
- Camera photos are turned upright.
- Targets Android 16, with edge-to-edge screens and predictive back.

### Fixed
- Dark edges on soft sticker outlines, and a stutter at the end of TGS loops.
- The keyboard hiding inputs in Settings.
- Stop and resume problems, duplicate rows, clearing the cache during a download, and crashes on double taps.

## [1.1.4] - 2026-07-19

### Added
- Background conversion service (`StickerConversionService`) with live notification progress.
- Single-category pack enforcement (preventing mixed static/animated stickers) and Room migration.
- Custom `ShimmerDrawable` skeleton placeholder for instant preview loading.
- Root-level Telegram pack thumbnail parsing and fallback support.
- Release signing configuration from properties and custom APK output naming.
- Robolectric testing framework and updated CI pipeline workflow.

### Fixed
- App relaunching from scratch on tapping progress notification (configured singleTop/launch flags).

## [1.1.3] - 2026-07-01

### Added
- Comprehensive unit tests for core conversion components
- Accessibility support with contentDescription for all sticker images
- KDoc documentation for public APIs
- ProGuard rules for release builds
- Robolectric test framework for Android unit testing
- Detekt static analysis configuration
- GitHub Actions CI pipeline (lint → test → build APK)

### Changed
- Migrated from KAPT to KSP for 2× faster build times
- Updated AndroidX dependencies (core-ktx 1.13.1, material 1.12.0)
- Improved code documentation with detailed KDoc comments
- Replaced magic numbers with named constants
- Bot token now loaded via BuildConfig from local.properties

### Removed
- Unused Jsoup dependency
- Hardcoded Telegram bot token from source code
- Legacy English documentation (79 files, 21k lines)

### Fixed
- Security: Removed exposed bot token from source code
- Build: Added ProGuard rules to prevent JNI/Room obfuscation

## [1.1.2] - 2026-02-27

### Added
- Performance improvements for sticker conversion
- Enhanced build configuration for proper APK signing

### Changed
- Updated documentation structure and organization
- Simplified README with links to comprehensive documentation

### Fixed
- Splash screen version display now uses BuildConfig dynamically
- Various bug fixes and stability improvements

## [1.1.1]

### Fixed
- Minor bug fixes and performance optimizations

## [1.1.0] - 2026-02-26

### Added
- Initial public release
- Telegram sticker pack import functionality
- Support for static, TGS (Lottie), and WEBM animated stickers
- Native WebP encoding via JNI for optimal performance
- Manual sticker upload feature
- WhatsApp content provider for seamless export

### Technical Highlights
- MVVM architecture with Repository pattern
- Room database for local persistence
- Hardware-accelerated MediaCodec for WEBM decoding
- Custom YUV to RGB color space conversion
- Adaptive compression loop to meet WhatsApp's 500KB limit

[Unreleased]: https://github.com/MaheshSharan/Tel2WhatSticker/compare/v1.2.2...HEAD
[1.2.2]: https://github.com/MaheshSharan/Tel2WhatSticker/releases/tag/v1.2.2
[1.2.1]: https://github.com/MaheshSharan/Tel2WhatSticker/releases/tag/v1.2.1
[1.2.0]: https://github.com/MaheshSharan/Tel2WhatSticker/releases/tag/v1.2.0
[1.1.4]: https://github.com/MaheshSharan/Tel2WhatSticker/releases/tag/v1.1.4
[1.1.3]: https://github.com/MaheshSharan/Tel2WhatSticker/releases/tag/v1.1.3
[1.1.2]: https://github.com/MaheshSharan/Tel2WhatSticker/releases/tag/v1.1.2
[1.1.0]: https://github.com/MaheshSharan/Tel2WhatSticker/releases/tag/v1.1.0
