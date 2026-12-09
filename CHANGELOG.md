# Changelog

All notable changes to Tel2What - Telegram to WhatsApp Sticker Converter will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.2.0] - 2026-12-07

### Added
- Transparent video stickers: WebM alpha channel is now decoded (own Matroska demuxer + second VP9 decode pass); previously every video sticker got a black background.
- Animated GIFs in manual upload become animated stickers.
- Resume: re-opening a partly converted pack continues where it stopped and retries failed stickers.
- Share a pack link from Telegram (or open a t.me/addstickers link) straight into the app.
- Bottom navigation tabs for Home, My Packs and Settings; tap a pack in My Packs to open it.
- System splash screen, edge-to-edge layout, predictive back, photo picker (no storage permission).

### Changed
- Animated quality: frames rendered at 20 fps and encoded quality-first (85 → 25) with libwebp method 4 and sharp YUV, stepping fps down only when a sticker would exceed 500 KB.
- Static stickers try lossless WebP first, then the highest lossy quality that fits 100 KB.
- Large or rotated photos are decoded at sticker size with EXIF orientation applied.
- WhatsApp refreshes an edited pack: image_data_version is bumped on every export.
- Target SDK 36 (Android 16), AGP 8.10, Gradle 8.11; release builds shrink resources and strip debug logs.

### Fixed
- Native encoder read premultiplied pixels as straight alpha, darkening semi-transparent edges.
- TGS loops repeated their first frame at the end of every cycle.
- Build failure in the native bridge (missing semicolons).
- Stopping a conversion could not be resumed; workers kept running after Stop or after switching packs.
- Re-entering the conversion screen re-inserted the whole pack.
- Possible crash when the foreground service was stopped right after starting.
- Lost navigation events, double-tap navigation crashes, duplicate manual packs on back navigation.
- Selection was reset every time a pack was reopened.
- Deleting a pack while it was converting; "Clear cache" deleting in-progress downloads.
- Low-contrast secondary text and bottom navigation colours.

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
