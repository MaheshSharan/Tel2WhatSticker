# How conversion works

Everything here runs on the phone. The code is in [`engine/`](../../app/src/main/java/com/maheshsharan/tel2what/engine) and [`ConversionManager.kt`](../../app/src/main/java/com/maheshsharan/tel2what/service/ConversionManager.kt).

```text
download (12 at once) ─▶ detect format ─▶ decode ─▶ fit to 512×512 ─▶ encode WebP ─▶ validate
```

## WhatsApp's limits

| | Still | Animated | Pack icon |
|---|---|---|---|
| **Size** | 512 × 512 | 512 × 512 | 96 × 96 |
| **File** | up to 100 KB | up to 500 KB | up to 50 KB |
| **Length** | – | up to 10 s, at least 2 frames | – |

A pack holds 3 to 30 stickers and can't mix still and animated ones.

## Decoding

The format is read from the file's first bytes, not its name.

| Format | Decoder | Notes |
|---|---|---|
| TGS | Lottie | Rendered at 20 fps |
| WebM | `WebmDemuxer` + `MediaCodec` | Transparency is a separate stream with its own decoder, joined to the colour in C++ |
| GIF | Glide's GIF decoder | Delays of 10 ms or less become 100 ms, as in browsers |
| Animated WebP | `libwebp` | Same delay rule as GIF |
| Still image | `ImageDecoder` | Camera photos are turned upright |

- Animations longer than 10 s are cut, not sped up.
- When frames are dropped, their time goes to the frame before, so playback speed stays the same.
- A still image in an animated pack becomes two 500 ms frames. WhatsApp rejects animated stickers with one frame, so if every frame looks the same, one corner pixel changes slightly to keep two.

## Encoding still stickers

Lossless WebP first. If that is over 100 KB, lossy quality 100, then a binary search for the highest quality that fits.

## Encoding animated stickers

Eight steps, from best to smallest:

| Step | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 |
|---|---|---|---|---|---|---|---|---|
| **fps** | 20 | 20 | 15 | 15 | 12 | 10 | 8 | 5 |
| **Quality** | 82 | 68 | 72 | 56 | 60 | 50 | 40 | 25 |

1. Encode step 8 first. It is quick, and its size predicts which step will fit 500 KB.
2. Encode the predicted step. Each real size improves the next prediction.
3. Stop when no better step can fit, and keep the best result.
4. If even step 8 is too big, try it once more with slower, tighter compression.

## Work at the same time

| Work | Limit |
|---|---|
| Downloads | 12 |
| Conversions | 4 |
| Animated conversions | 4 with 8+ cores and 6 GB+ RAM, 2 with 6+ cores, otherwise 1 |
| GIF and animated WebP | 2, because they can hold many more frames |

Downloads don't wait for conversion. If the proxy is busy (HTTP 429), the app waits 10 seconds and tries again, up to 7 times per sticker.

## Export

Selections over 30 are split into packs of 3 to 30. A last pack of 1 or 2 borrows from the one before: 31 becomes 28 + 3.
