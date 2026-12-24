#include <jni.h>
#include <cstdint>
#include <cstring>
#include <vector>
#include <android/bitmap.h>
#include <android/log.h>
#include "webp/encode.h"
#include "webp/mux.h"
#include "webp/demux.h"
#include "auth_key.h"

#define LOG_TAG "Tel2What:NativeWebp"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

// Android RGBA_8888 bitmaps are premultiplied; libwebp expects straight alpha.
// Importing premultiplied pixels as-is darkens every semi-transparent edge.
void copyUnpremultiplied(const uint8_t* src, uint32_t stride, int width, int height, uint8_t* dst) {
    for (int y = 0; y < height; ++y) {
        const uint8_t* s = src + static_cast<size_t>(y) * stride;
        uint8_t* d = dst + static_cast<size_t>(y) * width * 4;
        for (int x = 0; x < width; ++x, s += 4, d += 4) {
            const uint32_t a = s[3];
            if (a == 255) {
                d[0] = s[0]; d[1] = s[1]; d[2] = s[2];
            } else if (a == 0) {
                d[0] = d[1] = d[2] = 0;
            } else {
                d[0] = static_cast<uint8_t>((s[0] * 255u + a / 2) / a);
                d[1] = static_cast<uint8_t>((s[1] * 255u + a / 2) / a);
                d[2] = static_cast<uint8_t>((s[2] * 255u + a / 2) / a);
            }
            d[3] = static_cast<uint8_t>(a);
        }
    }
}

inline uint8_t clamp255(int v) { return static_cast<uint8_t>(v < 0 ? 0 : (v > 255 ? 255 : v)); }

} // namespace

extern "C"
JNIEXPORT jbyteArray JNICALL
Java_com_maheshsharan_tel2what_data_network_ProxyAuthManager_nativeDecodeAppKey(
        JNIEnv* env, jobject /* thiz */) {
    std::vector<uint8_t> key = tel2what_auth::decodeAppRegKey();
    jbyteArray out = env->NewByteArray(static_cast<jsize>(key.size()));
    if (out != nullptr) {
        env->SetByteArrayRegion(out, 0, static_cast<jsize>(key.size()),
                                reinterpret_cast<const jbyte*>(key.data()));
    }
    std::fill(key.begin(), key.end(), 0);
    return out;
}

// Encodes all frames into out. libwebp drops a frame that looks like the one before it, so a sticker
// that never moves would end up with one frame, and WhatsApp rejects the whole pack for that.
// nudge_last changes the alpha of one corner pixel by 1/255 in the last frame, which keeps it.
static bool encodeFrames(JNIEnv* env, jobjectArray bitmaps, const jint* durations, int frame_count,
                         int width, int height, const WebPConfig& config,
                         const WebPAnimEncoderOptions& enc_options, bool nudge_last, WebPData* out) {
    WebPAnimEncoder* enc = WebPAnimEncoderNew(width, height, &enc_options);
    if (enc == nullptr) return false;

    std::vector<uint8_t> straight(static_cast<size_t>(width) * height * 4);
    bool ok = true;
    int timestamp_ms = 0;

    for (int i = 0; i < frame_count && ok; ++i) {
        jobject bitmap = env->GetObjectArrayElement(bitmaps, i);
        AndroidBitmapInfo info;
        void* pixels = nullptr;
        if (bitmap == nullptr ||
            AndroidBitmap_getInfo(env, bitmap, &info) < 0 ||
            info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
            static_cast<int>(info.width) != width || static_cast<int>(info.height) != height ||
            AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) {
            LOGE("Invalid bitmap at frame %d", i);
            ok = false;
        } else {
            copyUnpremultiplied(static_cast<const uint8_t*>(pixels), info.stride, width, height, straight.data());
            AndroidBitmap_unlockPixels(env, bitmap);
            if (nudge_last && i == frame_count - 1) straight[3] = straight[3] == 0 ? 1 : straight[3] - 1;

            WebPPicture pic;
            if (!WebPPictureInit(&pic)) {
                ok = false;
            } else {
                pic.width = width;
                pic.height = height;
                pic.use_argb = 1;
                ok = WebPPictureImportRGBA(&pic, straight.data(), width * 4) &&
                     WebPAnimEncoderAdd(enc, &pic, timestamp_ms, &config);
                if (!ok) LOGE("Encode failed at frame %d (error %d)", i, pic.error_code);
                WebPPictureFree(&pic);
            }
        }
        if (bitmap != nullptr) env->DeleteLocalRef(bitmap);
        timestamp_ms += durations[i];
    }
    if (ok) {
        ok = WebPAnimEncoderAdd(enc, nullptr, timestamp_ms, nullptr) && WebPAnimEncoderAssemble(enc, out);
        if (!ok) LOGE("Assemble failed: %s", WebPAnimEncoderGetError(enc));
    }
    WebPAnimEncoderDelete(enc);
    return ok;
}

static uint32_t countFrames(const WebPData& webp) {
    WebPDemuxer* demux = WebPDemux(&webp);
    if (demux == nullptr) return 0;
    const uint32_t count = WebPDemuxGetI(demux, WEBP_FF_FRAME_COUNT);
    WebPDemuxDelete(demux);
    return count;
}

extern "C"
JNIEXPORT jbyteArray JNICALL
Java_com_maheshsharan_tel2what_engine_encoder_AnimatedWebpEncoder_encodeAnimatedWebpNative(
        JNIEnv* env, jobject /* thiz */,
        jobjectArray bitmaps,
        jintArray durations_ms,
        jint width, jint height,
        jint quality,
        jint method,
        jboolean minimize_size) {

    const jsize frame_count = env->GetArrayLength(bitmaps);
    if (frame_count <= 0 || env->GetArrayLength(durations_ms) != frame_count) return nullptr;

    WebPAnimEncoderOptions enc_options;
    WebPConfig config;
    if (!WebPAnimEncoderOptionsInit(&enc_options) || !WebPConfigInit(&config)) {
        LOGE("libwebp version mismatch");
        return nullptr;
    }
    enc_options.anim_params.loop_count = 0;   // WhatsApp requires infinite loop
    enc_options.allow_mixed = 1;              // per-frame lossy/lossless choice
    enc_options.minimize_size = minimize_size ? 1 : 0;

    config.quality = static_cast<float>(quality);
    config.lossless = 0;
    config.method = method < 0 ? 0 : (method > 6 ? 6 : method);
    config.use_sharp_yuv = 0;                 // sharp YUV doubles encode time and grows the file
    config.alpha_quality = 100;
    if (!WebPValidateConfig(&config)) return nullptr;

    jint* durations = env->GetIntArrayElements(durations_ms, nullptr);
    WebPData webp_data;
    WebPDataInit(&webp_data);
    bool ok = encodeFrames(env, bitmaps, durations, frame_count, width, height, config, enc_options, false, &webp_data);
    if (ok && frame_count > 1 && countFrames(webp_data) < 2) {
        WebPDataClear(&webp_data);
        ok = encodeFrames(env, bitmaps, durations, frame_count, width, height, config, enc_options, true, &webp_data);
    }
    env->ReleaseIntArrayElements(durations_ms, durations, JNI_ABORT);

    jbyteArray result = nullptr;
    if (ok) {
        result = env->NewByteArray(static_cast<jsize>(webp_data.size));
        if (result != nullptr) {
            env->SetByteArrayRegion(result, 0, static_cast<jsize>(webp_data.size),
                                    reinterpret_cast<const jbyte*>(webp_data.bytes));
        }
    }
    WebPDataClear(&webp_data);
    return result;
}

// Converts one decoded YUV 4:2:0 frame (any plane layout, from android.media.Image)
// plus an optional tightly packed alpha plane into a premultiplied RGBA_8888 bitmap.
// BT.601 limited range, which is what libvpx produces for Telegram stickers.
extern "C"
JNIEXPORT jboolean JNICALL
Java_com_maheshsharan_tel2what_engine_decoder_YuvConverter_nativeYuvToBitmap(
        JNIEnv* env, jobject /* thiz */,
        jobject y_buf, jint y_row_stride, jint y_pixel_stride,
        jobject u_buf, jobject v_buf, jint uv_row_stride, jint uv_pixel_stride,
        jbyteArray alpha, jint crop_left, jint crop_top,
        jobject bitmap) {

    auto* yp = static_cast<const uint8_t*>(env->GetDirectBufferAddress(y_buf));
    auto* up = static_cast<const uint8_t*>(env->GetDirectBufferAddress(u_buf));
    auto* vp = static_cast<const uint8_t*>(env->GetDirectBufferAddress(v_buf));
    if (yp == nullptr || up == nullptr || vp == nullptr) return JNI_FALSE;

    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0 ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) {
        return JNI_FALSE;
    }
    const int width = static_cast<int>(info.width);
    const int height = static_cast<int>(info.height);

    jbyte* alpha_bytes = nullptr;
    if (alpha != nullptr) {
        if (env->GetArrayLength(alpha) < width * height) {
            AndroidBitmap_unlockPixels(env, bitmap);
            return JNI_FALSE;
        }
        alpha_bytes = env->GetByteArrayElements(alpha, nullptr);
    }
    const auto* ap = reinterpret_cast<const uint8_t*>(alpha_bytes);

    for (int y = 0; y < height; ++y) {
        const uint8_t* yrow = yp + static_cast<size_t>(y + crop_top) * y_row_stride + crop_left * y_pixel_stride;
        const size_t uv_off = static_cast<size_t>((y + crop_top) >> 1) * uv_row_stride;
        auto* out = static_cast<uint8_t*>(pixels) + static_cast<size_t>(y) * info.stride;
        for (int x = 0; x < width; ++x, out += 4) {
            const int luma = yrow[x * y_pixel_stride] - 16;
            const int c = 1192 * (luma < 0 ? 0 : luma);
            const size_t uv = uv_off + static_cast<size_t>((x + crop_left) >> 1) * uv_pixel_stride;
            const int u = up[uv] - 128;
            const int v = vp[uv] - 128;
            int r = clamp255((c + 1634 * v) >> 10);
            int g = clamp255((c - 833 * v - 400 * u) >> 10);
            int b = clamp255((c + 2066 * u) >> 10);
            const int a = ap != nullptr ? ap[static_cast<size_t>(y) * width + x] : 255;
            if (a != 255) {
                r = (r * a + 127) / 255;
                g = (g * a + 127) / 255;
                b = (b * a + 127) / 255;
            }
            out[0] = static_cast<uint8_t>(r);
            out[1] = static_cast<uint8_t>(g);
            out[2] = static_cast<uint8_t>(b);
            out[3] = static_cast<uint8_t>(a);
        }
    }

    if (alpha_bytes != nullptr) env->ReleaseByteArrayElements(alpha, alpha_bytes, JNI_ABORT);
    AndroidBitmap_unlockPixels(env, bitmap);
    return JNI_TRUE;
}

// ---- Animated WebP decoding (manual uploads) ----------------------------------------------
// WebPAnimDecoder keeps pointers into the input, so the handle owns a copy of the file bytes.
namespace {
struct AnimHandle {
    std::vector<uint8_t> bytes;
    WebPAnimDecoder* decoder = nullptr;
    int width = 0;
    int height = 0;
};
} // namespace

extern "C"
JNIEXPORT jlong JNICALL
Java_com_maheshsharan_tel2what_engine_decoder_AnimatedWebpDecoder_nativeOpen(
        JNIEnv* env, jobject /* thiz */, jbyteArray data, jintArray out_info) {
    auto* handle = new AnimHandle();
    const jsize size = env->GetArrayLength(data);
    handle->bytes.resize(static_cast<size_t>(size));
    env->GetByteArrayRegion(data, 0, size, reinterpret_cast<jbyte*>(handle->bytes.data()));

    WebPAnimDecoderOptions options;
    if (!WebPAnimDecoderOptionsInit(&options)) {
        delete handle;
        return 0;
    }
    options.color_mode = MODE_rgbA; // premultiplied, the layout Android bitmaps use
    options.use_threads = 0;
    WebPData webp = {handle->bytes.data(), handle->bytes.size()};
    handle->decoder = WebPAnimDecoderNew(&webp, &options);
    WebPAnimInfo info;
    if (handle->decoder == nullptr || !WebPAnimDecoderGetInfo(handle->decoder, &info)) {
        if (handle->decoder != nullptr) WebPAnimDecoderDelete(handle->decoder);
        delete handle;
        return 0;
    }
    handle->width = static_cast<int>(info.canvas_width);
    handle->height = static_cast<int>(info.canvas_height);
    const jint values[3] = {handle->width, handle->height, static_cast<jint>(info.frame_count)};
    env->SetIntArrayRegion(out_info, 0, 3, values);
    return reinterpret_cast<jlong>(handle);
}

// Renders the next frame into bitmap (canvas size, RGBA_8888). Returns the frame's end time in ms,
// or -1 when there are no more frames or decoding failed.
extern "C"
JNIEXPORT jint JNICALL
Java_com_maheshsharan_tel2what_engine_decoder_AnimatedWebpDecoder_nativeNextFrame(
        JNIEnv* env, jobject /* thiz */, jlong ptr, jobject bitmap) {
    auto* handle = reinterpret_cast<AnimHandle*>(ptr);
    if (handle == nullptr || !WebPAnimDecoderHasMoreFrames(handle->decoder)) return -1;
    uint8_t* frame = nullptr;
    int timestamp = 0;
    if (!WebPAnimDecoderGetNext(handle->decoder, &frame, &timestamp)) return -1;

    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0 ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        static_cast<int>(info.width) != handle->width || static_cast<int>(info.height) != handle->height ||
        AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) {
        return -1;
    }
    const size_t row = static_cast<size_t>(handle->width) * 4;
    for (int y = 0; y < handle->height; ++y) {
        memcpy(static_cast<uint8_t*>(pixels) + static_cast<size_t>(y) * info.stride, frame + y * row, row);
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    return timestamp;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_maheshsharan_tel2what_engine_decoder_AnimatedWebpDecoder_nativeClose(
        JNIEnv* /* env */, jobject /* thiz */, jlong ptr) {
    auto* handle = reinterpret_cast<AnimHandle*>(ptr);
    if (handle == nullptr) return;
    WebPAnimDecoderDelete(handle->decoder);
    delete handle;
}
