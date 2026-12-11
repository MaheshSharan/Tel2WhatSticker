# Sticker Conversion Pipeline - Technical Documentation

## Overview

Tel2What converts Telegram sticker packs (`TGS`, `WebM`, `WEBP`) and user-picked local media (`PNG`, `JPG`, `GIF`, animated `WebP`) into WhatsApp-compliant stickers on-device.

### WhatsApp Constraints

| Type | Format | Dimensions | Max Size | Timing / Pack Rules |
|---|---|---|---|---|
| **Static sticker** | WebP (`lossless` or `lossy`) | `512 × 512` px | `≤ 100 KB` | `3–30` stickers per pack; cannot mix with animated |
| **Animated sticker** | Animated WebP | `512 × 512` px | `≤ 500 KB` | Duration `≤ 10 s`, infinite loop (`loop_count = 0`), `≥ 2` frames (`≥ 16 ms`/frame) |
| **Tray icon** | WebP | `96 × 96` px | `≤ 50 KB` | One icon per WhatsApp export batch |

---

## End-to-End Architecture

```text
ConversionManager (6 downloaders ─▶ Channel(10) ─▶ 4 converters)
        │
        ▼
StickerConversionEngine.detect(file)  [magic-byte detection]
  ├── TGS           ─▶ TgsDecoder ─▶ FrameExtractor (20 fps, cut ≤ 10 s)
  ├── WEBM          ─▶ WebmDemuxer ─▶ WebmDecoder (color + alpha MediaCodec) ─▶ YuvConverter (JNI)
  ├── GIF           ─▶ GifDecoder ─▶ 512px per-frame fit ─▶ resample (20 fps clock)
  ├── ANIMATED_WEBP ─▶ AnimatedWebpDecoder (native WebPAnimDecoder) ─▶ resample (20 fps clock)
  └── STILL         ─▶ StillImageDecoder ─▶ StaticStickerConverter (or 2×500 ms if animated pack)
        │
        ▼
FrameNormalizer (512×512 transparent canvas) + FrameTimingAdjuster (1× duration preservation)
        │
        ▼
StickerConversionEngine.encodeLadder ─▶ AnimatedWebpEncoder ─▶ webp_native_bridge.cpp (libwebp)
        │
        ▼
WhatsAppStickerValidator ─▶ READY / FAILED  ──▶ BatchPartitioner (3–30 batches at export)
```

---

## 1. Format Detection (`StickerConversionEngine.detect`)

Input files are classified by header magic bytes rather than file extension:

- `TGS`: Gzip header (`1F 8B`)
- `WEBM`: EBML header (`1A 45 DF A3`)
- `GIF`: `GIF8`
- `ANIMATED_WEBP`: `RIFF` + `WEBP` + `VP8X` chunk with animation flag (`byte[20] & 0x02 != 0`)
- `STILL`: Fallback for still images (`PNG`, `JPG`, still `WebP`, etc.). When a still image is placed into an animated pack, it is encoded across two 500 ms frames so WhatsApp accepts the animation.

---

## 2. Decoding Pipeline

### TGS (`TgsDecoder.kt`, `FrameExtractor.kt`)
- Decompresses gzipped JSON via `LottieCompositionFactory.fromJsonInputStreamSync` with `cacheKey = null` (avoids holding unused animations in Lottie's memory cache).
- Renders vector frames at `targetFps = 20` up to `maxDurationMs = 10_000`.
- Animations longer than 10 seconds are **trimmed rather than sped up** (`lengthMs = min(nativeMs, 10_000)`).
- Sampling uses `progress = (i * lengthMs / frameCount) / nativeMs` (never reaching `1.0`) so loops do not duplicate frame 0 and stutter. Minimum frame count is clamped to `2`.

### WebM (`WebmDemuxer.kt`, `WebmDecoder.kt`, `YuvConverter.kt`)
- Android's `MediaExtractor` drops Matroska `BlockAdditional` data, which Telegram uses to store VP8/VP9 alpha masks. `WebmDemuxer` parses the EBML tracks and clusters directly to extract both primary color packets and `BlockAdditional` alpha packets (falling back to `MediaExtractor` without alpha if custom demuxing rejects a container).
- When alpha packets are present, `WebmDecoder` launches two concurrent software-preferred `MediaCodec` pipelines (`COLOR_FormatYUV420Flexible`) over `coroutineScope`: one decodes luma alpha planes (`YuvConverter.lumaPlane`) while the other decodes color planes.
- `YuvConverter.toBitmap` calls `nativeYuvToBitmap` in [webp_native_bridge.cpp](../../app/src/main/cpp/webp_native_bridge.cpp) to convert BT.601 limited-range YUV 4:2:0 + optional tightly packed alpha directly into premultiplied `RGBA_8888` bitmaps, honoring arbitrary row/pixel strides and image crop rects.
- `buildTimelinePreservingDuration` matches decoded PTS timestamps within a 2 ms tolerance and transfers dropped slot durations onto the kept frame so total playback speed stays 1×.

### GIF (`GifDecoder.kt`)
- Decodes frames with Glide's `StandardGifDecoder` backed by Glide's bitmap/array pools.
- Shrinks each decoded frame to `512 × 512` immediately (`FrameNormalizer.fittedCopy`) to prevent full-resolution multi-frame allocations.
- Normalizes `≤ 10 ms` GIF delays to `100 ms` (matching browser behavior) and passes decoded frames through `StickerConversionEngine.resample` onto the 20 fps clock.

### Animated WebP (`AnimatedWebpDecoder.kt`)
- Calls libwebp's `WebPAnimDecoder` via JNI (`nativeOpen`, `nativeNextFrame`, `nativeClose`) in `MODE_rgbA` (premultiplied RGBA matching Android bitmaps).
- Fits each frame to `512 px` on decode, treats `≤ 10 ms` delays as `100 ms`, stops at `10 s`, and resamples onto the 20 fps clock.

### Still Images (`StillImageDecoder.kt`, `StaticStickerConverter.kt`)
- Uses `ImageDecoder` on Android 11+ (with `BitmapFactory` `inSampleSize` fallback) to apply EXIF orientation automatically and decode directly to `≤ 512 px` in `ALLOCATOR_SOFTWARE`.
- `StaticStickerConverter` tries `WEBP_LOSSLESS` first; if the file exceeds `100 KB`, it binary-searches `WEBP_LOSSY` quality (`10..100`) to preserve maximum sharpness within budget.

---

## 3. Frame Normalization & Timing (`FrameNormalizer.kt`, `FrameTimingAdjuster.kt`)

- **Canvas Normalization (`FrameNormalizer`)**: Fits any source image proportionally inside a transparent `512 × 512` `ARGB_8888` canvas using bilinear filtering and anti-aliasing, clamping scaled dimensions to `>= 1 px` to avoid crashes on extreme aspect ratios.
- **Timing Preservation (`FrameTimingAdjuster`)**:
  - `selectPresentationTimes`: Samples variable-rate timestamps onto an even `targetFps` grid while keeping real-time playback speed.
  - `decimateFps`: Drops frames proportionally when stepping down FPS and adds each dropped frame's duration to the preceding kept frame.
  - `capTotal`: Enforces `MIN_FRAME_MS = 16 ms` (safely above the `≤ 10 ms` browser 100 ms quirk) and trims total duration at `10_000 ms`.

---

## 4. Native Encoding & Compression Ladder

### JNI Bridge ([webp_native_bridge.cpp](../../app/src/main/cpp/webp_native_bridge.cpp), `AnimatedWebpEncoder.kt`)
- Converts Android premultiplied `RGBA_8888` pixels back to **straight alpha** via `copyUnpremultiplied` before calling `WebPPictureImportRGBA`, preventing darkened semi-transparent sticker edges.
- Configures libwebp's `WebPAnimEncoder`:
  - `loop_count = 0` (infinite loop)
  - `allow_mixed = 1` (per-frame lossy/lossless selection)
  - `use_sharp_yuv = 1`, `alpha_quality = 100`, `thread_level = 1`
  - `method = 2` on standard ladder passes; `method = 4` + `minimize_size = 1` on tight fallback pass.

### Quality-First Compression Ladder (`ConversionConfig.kt`)

`StickerConversionEngine` attempts `(fps, quality)` pairs in descending visual quality until encoded bytes fit `≤ 500 KB`:

```text
Ladder: (20, 82) ─▶ (20, 68) ─▶ (15, 72) ─▶ (15, 56) ─▶ (12, 60) ─▶ (10, 50) ─▶ (8, 40) ─▶ (5, 25)
  │
  ├─ size ≤ 500 KB ──▶ Validate ──▶ Success
  │
  ├─ ratio = size / 500 KB > 1.7 (on same-fps first quality) ──▶ skip 2 steps
  │
  └─ all ladder steps > 500 KB ──▶ tight fallback: (5, 25), method = 4, minimizeSize = true
```

---

## 5. Concurrency, Lifecycle & Multi-Batch Output

- **Download/Convert Pipeline (`ConversionManager.kt`)**: Runs `6` parallel proxy download workers feeding a bounded `Channel(10)` consumed by `4` conversion workers, tracking live download throughput (`bytes/sec`), cancellation across jobs/deletions, and foreground notification updates.
- **Engine Semaphores (`StickerConversionEngine.kt`)**:
  - `staticSemaphore = Semaphore(4)`
  - `animatedSemaphore = Semaphore(2)` on devices with `≥ 6` CPU cores, otherwise `Semaphore(1)`.
- **State Machine**: `DOWNLOADING → CONVERTING → READY` (or `FAILED` / user-initiated `STOPPED`). Resuming retains `READY` stickers and retries unfinished/stopped items.
- **Validation & Batching (`WhatsAppStickerValidator.kt`, `BatchPartitioner.kt`)**:
  - Verifies output existence, non-empty file, `≤ 100 KB` (static) / `≤ 500 KB` (animated), and exact `512 × 512` bounds via `BitmapFactory.Options`.
  - Selections above `30` stickers split at export time into `3–30` sticker WhatsApp packs (rebalancing remainders such as `31 → 28 + 3` and `32 → 29 + 3`).
