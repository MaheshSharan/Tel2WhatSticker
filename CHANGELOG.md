# Changelog

All notable changes to Tel2What - Telegram to WhatsApp Sticker Converter will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- **A duck mascot**, drawn for this app and animated with the Lottie library it already uses. He has his own outfit, face and pose on each screen: a pilot, a bouncer and a chat sticker in the redesigned onboarding, leaning on or waving from the import card on Home, running along the progress bar while a pack converts, sitting in an empty box when there are no packs, unplugged when offline, and celebrating when a pack is added. He stays still when system animations are off.

### Changed
- **Faster conversion**: a cheap low-quality probe predicts which quality step fits 500 KB instead of re-encoding every step, sharp YUV is off, still images try quality 100 first, and devices with 8 cores and 6 GB+ RAM convert 4 animated stickers at once (was 2).
- **Faster downloads**: 12 parallel downloads (was 6) that no longer wait for conversion, and the proxy Worker now runs next to Telegram's API in Amsterdam.
- The download speed readout shows the last second of network traffic instead of an average diluted by conversion time, then says "Downloaded, now converting" once every download has ended.
- **Conversion screen**: failed stickers are counted and can be retried, status labels are readable in light mode, and Home shows a card that leads back to a running conversion. Starting a second pack asks first.
- **Create from images**: images that can't be converted are marked, and you are told when some were skipped.
- **Accessibility**: large text no longer cuts off buttons, stickers have their own TalkBack names, settings switches are labelled, and small buttons are easier to tap.
- **Look and wording**: matching titles on every screen, green dialogs with a red Delete, visible field outlines, a rounded update sheet, a light splash in light mode, more columns on wide screens, and "pack" instead of "batch".
- The app builds for devices with 16 KB memory pages.
- The privacy policy now describes the proxy, the per-install key and the update check.

### Fixed
- Crash when the phone rotated, was resized or switched dark mode on a screen with a list, which also stopped a running conversion.
- Export: pack names, authors and icons are kept when you go back to change the selection, scroll the list or leave the screen, and "Added" is saved even if Android closes the app while WhatsApp is open.
- Import: the found pack stays on screen after rotation.
- A second custom tray icon now shows in the preview.
- The Stop button keeps its shape while it says "Stopping…".
- Stickers failing when a large pack hit the proxy's rate limit: the app now waits and retries, and the per-device limit fits two full 120-sticker packs a minute.

## [1.2.0] - 2026-12-11

### Added
- **ECDSA Proxy & Parallel Pipeline**: Routed Telegram fetches through an ECDSA-authenticated Cloudflare Worker proxy (removing bot tokens from the APK), upgraded conversion to a 6-downloader / 4-converter pipeline with live download speed, and added **Convert all** / **First 30** choices for large packs.
- **Multi-Batch WhatsApp Export**: Removed the 30-sticker selection cap and automatically split larger selections into valid `3–30` sticker child packs via Export Hub with per-batch names, authors, custom tray icons, and `Added ✓` badges.
- **In-App Updater**: Checks GitHub Releases automatically on launch and manually in **Settings**, displays release notes, requires install permission before downloading, and verifies SHA-256 digest and signing certificate before installing.
- **Settings Preferences**: Added Default pack author prefill, Appearance (`Follow system` / `Light` / `Dark`), Auto-pick unexported stickers, and Prioritize first 30 preferences.
- **Format & UI Upgrades**: Transparent video WebM support (`WebmDemuxer` + native `YuvConverter`), GIF and animated WebP manual upload via Android Photo Picker, share-to-import links, redesigned **My Packs** cards, and WhatsApp-inspired dark surfaces with outlined/filled bottom navigation tabs.

### Changed
- Animated stickers encode at `20 fps` via a quality-first ladder (`82 → 25`, `method = 2` with `method = 4` fallback), trim `> 10 s` instead of speeding up, and preserve 1× frame durations; static stickers try lossless WebP before lossy binary search (`≤ 100 KB`).
- Camera photos decode EXIF-upright at sticker size; exports bump `image_data_version`; updated to Target SDK 36 (Android 16), edge-to-edge layout, predictive back, R8 shrinking, and Detekt static checks.

### Fixed
- Native RGBA un-premultiplication darkening soft sticker edges and TGS loop end-frame stutter.
- Soft-keyboard inset double-padding hiding Settings inputs while typing.
- Stop/resume conversion races, duplicate sticker/pack rows, cache clear touching active downloads, lost navigation events, and double-tap crashes.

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

## [Unreleased]

## [1.1.2] - 2024-12-XX

### Added
- Performance improvements for sticker conversion
- Enhanced build configuration for proper APK signing

### Changed
- Updated documentation structure and organization
- Simplified README with links to comprehensive documentation

### Fixed
- Splash screen version display now uses BuildConfig dynamically
- Various bug fixes and stability improvements

## [1.1.1] - 2024-XX-XX

### Fixed
- Minor bug fixes and performance optimizations

## [1.1.0] - 2024-XX-XX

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

[Unreleased]: https://github.com/MaheshSharan/Tel2WhatSticker/compare/v1.1.2...HEAD
[1.1.2]: https://github.com/MaheshSharan/Tel2WhatSticker/releases/tag/v1.1.2
[1.1.1]: https://github.com/MaheshSharan/Tel2WhatSticker/releases/tag/v1.1.1
[1.1.0]: https://github.com/MaheshSharan/Tel2WhatSticker/releases/tag/v1.1.0
