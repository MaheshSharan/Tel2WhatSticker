package com.maheshsharan.tel2what.engine

import android.content.Context
import android.util.Log
import com.maheshsharan.tel2what.engine.decoder.FrameExtractor
import com.maheshsharan.tel2what.engine.decoder.TgsDecoder
import com.maheshsharan.tel2what.engine.encoder.AnimatedWebpEncoder
import com.maheshsharan.tel2what.engine.frame.FrameData
import com.maheshsharan.tel2what.engine.frame.FrameNormalizer
import com.maheshsharan.tel2what.engine.frame.FrameTimingAdjuster
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Master orchestrator for Telegram sticker conversion to WhatsApp format.
 *
 * Routes input files through appropriate decoders and encoders:
 * - Static images (PNG, WEBP) → Direct WebP conversion
 * - TGS files (Lottie JSON) → Lottie rendering → Animated WebP
 * - WEBM files (VP8/VP9 video) → MediaCodec decode → Animated WebP
 * - Mixed packs → Static-to-animated wrapping (1-frame animated WebP)
 *
 * Concurrency control prevents OOM and thermal throttling:
 * - Static conversions: 4 parallel (lightweight)
 * - Animated conversions: 1 at a time (memory + CPU intensive)
 *
 * The engine automatically applies WhatsApp constraints via adaptive
 * compression loops (quality reduction + FPS decimation) to meet the
 * 500KB size limit for animated stickers.
 */
class StickerConversionEngine(private val context: Context) {

    private val staticConverter = StaticStickerConverter()
    
    private val config = ConversionConfig()

    // Concurrency controls:
    // Static is cheap, allow up to 4 parallel processing threads.
    // Animated (FFmpeg + CPU rendering) is massively expensive. Lock to 1 to prevent generic mid-tier thermal throttling or OOM.
    private val staticSemaphore = Semaphore(4)
    private val animatedSemaphore = Semaphore(1)

    /**
     * The master orchestrator for media pipelines. Automatically routes Telegram sticker forms 
     * out to the correct processing architecture safely scaling threads under memory pressure.
     */
    suspend fun convertSticker(
        inputFile: File,
        outputFile: File,
        isAnimatedPack: Boolean
    ): StickerConversionResult {
        
        Log.i("Tel2What:Engine", "=== CONVERSION START ===")
        Log.i("Tel2What:Engine", "Input: ${inputFile.name} (${inputFile.length()} bytes)")
        Log.i("Tel2What:Engine", "Input exists: ${inputFile.exists()}")
        Log.i("Tel2What:Engine", "Output: ${outputFile.name}")
        Log.i("Tel2What:Engine", "isAnimatedPack: $isAnimatedPack")
        
        if (!inputFile.exists()) {
            Log.e("Tel2What:Engine", "ERROR: Input file does not exist!")
            return StickerConversionResult.Failed("Input file does not exist: ${inputFile.name}")
        }
        
        if (inputFile.length() == 0L) {
            Log.e("Tel2What:Engine", "ERROR: Input file is empty (0 bytes)!")
            return StickerConversionResult.Failed("Input file is empty: ${inputFile.name}")
        }
        
        val fileName = inputFile.name.lowercase()
        val isTgs = fileName.endsWith(".tgs")
        val isWebm = fileName.endsWith(".webm")
        val isAnimatedFile = isTgs || isWebm

        Log.i("Tel2What:Engine", "File analysis: fileName='$fileName'")
        Log.i("Tel2What:Engine", "File type detection: isTgs=$isTgs, isWebm=$isWebm, isAnimatedFile=$isAnimatedFile")
        
        // 2. Routing and Thread Fencing
        val pipeline = when {
            isAnimatedFile -> "ANIMATED (${if (isTgs) "TGS" else "WEBM"})"
            isAnimatedPack -> "STATIC_AS_ANIMATED"
            else -> "STATIC"
        }
        Log.i("Tel2What:Engine", "Selected pipeline: $pipeline")
        
        return if (isAnimatedFile) {
            Log.i("Tel2What:Engine", "Entering animated pipeline (isTgs=$isTgs)")
            animatedSemaphore.withPermit {
                processAnimated(inputFile, outputFile, isTgs)
            }
        } else if (isAnimatedPack) {
            Log.i("Tel2What:Engine", "Entering static-as-animated pipeline")
            // Mixed Pack Case: Turn static image into a 1-frame animation
            animatedSemaphore.withPermit {
                processStaticAsAnimated(inputFile, outputFile)
            }
        } else {
            Log.i("Tel2What:Engine", "Entering static pipeline")
            staticSemaphore.withPermit {
                staticConverter.convert(inputFile, outputFile, config)
            }
        }
    }

    private suspend fun processStaticAsAnimated(inputFile: File, outputFile: File): StickerConversionResult = withContext(Dispatchers.IO) {
        var bitmap: android.graphics.Bitmap? = null
        var normalized: android.graphics.Bitmap? = null
        try {
            bitmap = android.graphics.BitmapFactory.decodeFile(inputFile.absolutePath)
                ?: return@withContext StickerConversionResult.Failed("Could not decode static file for animation wrapping.")

            normalized = FrameNormalizer.normalizeToSubCanvas(
                bitmap,
                config.targetWidth,
                config.targetHeight,
                recycleOriginal = true
            )
            if (normalized !== bitmap && !bitmap.isRecycled) {
                bitmap.recycle()
            }

            // WhatsApp requires > 1 frame for animated stickers; emit 2 frames of 500ms each.
            val frames = listOf(
                FrameData(normalized, 500),
                FrameData(normalized, 500)
            )

            val result = AnimatedWebpEncoder().encode(
                frames.map { it.bitmap }.toTypedArray(),
                frames.map { it.durationMs }.toIntArray(),
                outputFile,
                config.maxAnimatedQuality
            )

            if (result) {
                WhatsAppStickerValidator.validateOutput(outputFile, true, config)
            } else {
                StickerConversionResult.Failed("JNI failed to wrap static image as animation.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Tel2What:Engine", "StaticAsAnimated: Exception occurred", e)
            StickerConversionResult.Failed("Failed to wrap static as animated", e)
        } finally {
            if (normalized != null && !normalized.isRecycled) normalized.recycle()
            if (bitmap != null && bitmap !== normalized && !bitmap.isRecycled) bitmap.recycle()
        }
    }

    private suspend fun processAnimated(inputFile: File, outputFile: File, isTgs: Boolean): StickerConversionResult = withContext(Dispatchers.IO) {
        var frames = emptyList<FrameData>()
        val startTimeMs = System.currentTimeMillis()
        try {
            Log.i("Tel2What:Engine", "ProcessAnimated: Starting ${if (isTgs) "TGS" else "WEBM"} pipeline")
            
            // STEP 1: Decoder Format Routing
            if (isTgs) {
                Log.i("Tel2What:Engine", "ProcessAnimated: Decoding TGS file")
                val composition = TgsDecoder.decode(inputFile, context.cacheDir)
                if (composition == null) {
                    Log.e("Tel2What:Engine", "ProcessAnimated: TGS decoder returned null composition")
                    return@withContext StickerConversionResult.Failed("TGS LottieComposition failed to decode.")
                }
                
                Log.i("Tel2What:Engine", "ProcessAnimated: TGS composition decoded, duration=${composition.duration}ms")
                Log.i("Tel2What:Engine", "ProcessAnimated: Extracting frames at ${config.targetFps}fps")
                
                frames = FrameExtractor.extractFromLottie(
                    composition,
                    config.targetWidth,
                    config.targetHeight,
                    config.targetFps,
                    config.maxDurationMs
                )
                
                Log.i("Tel2What:Engine", "ProcessAnimated: TGS extracted ${frames.size} frames")
            } else {
                val rawFrames = com.maheshsharan.tel2what.engine.decoder.WebmDecoderSimple.decode(
                    inputFile,
                    config.targetFps,
                    config.maxDurationMs
                )
                if (rawFrames.isEmpty()) {
                    return@withContext StickerConversionResult.Failed("WebM yielded 0 frames.")
                }

                val normalizedList = mutableListOf<FrameData>()
                try {
                    for (frame in rawFrames) {
                        val norm = FrameNormalizer.normalizeToSubCanvas(
                            frame.bitmap,
                            config.targetWidth,
                            config.targetHeight,
                            recycleOriginal = true
                        )
                        normalizedList.add(FrameData(bitmap = norm, durationMs = frame.durationMs))
                    }
                    frames = normalizedList
                } catch (t: Throwable) {
                    normalizedList.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
                    rawFrames.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
                    throw t
                }
            }

            if (frames.isEmpty()) {
                return@withContext StickerConversionResult.Failed("Failed to extract structural frames natively.")
            }

            // STEP 2: Adaptive Quality + FPS Compression Loop (High quality first, fit <= 500KB)
            val encoder = AnimatedWebpEncoder()
            val fpsSteps = listOf(config.targetFps, 10, 8, 5).filter { it <= config.targetFps }.distinct()
            val qualitySteps = listOf(config.maxAnimatedQuality, 65, 50, 35, config.minAnimatedQuality)
                .filter { it in config.minAnimatedQuality..config.maxAnimatedQuality }
                .distinct()

            var success = false
            var usedFps = config.targetFps
            var usedQuality = config.maxAnimatedQuality
            var finalFrameCount = frames.size

            pipeline@ for (fps in fpsSteps) {
                val decimatedFrames = FrameTimingAdjuster.decimateFps(frames, config.targetFps, fps)
                if (decimatedFrames.size < 2) continue

                val bitmaps = decimatedFrames.map { it.bitmap }.toTypedArray()
                val durations = decimatedFrames.map { it.durationMs }.toIntArray()

                for (q in qualitySteps) {
                    val encodedOk = encoder.encode(bitmaps, durations, outputFile, q)
                    if (encodedOk) {
                        val size = outputFile.length()
                        if (size in 1..config.maxAnimatedSizeBytes) {
                            success = true
                            usedFps = fps
                            usedQuality = q
                            finalFrameCount = decimatedFrames.size
                            break@pipeline
                        }
                    }
                }
            }
            val endTimeMs = System.currentTimeMillis()

            if (!success) {
                return@withContext StickerConversionResult.Failed("Could not compress animation under 500KB constraint via JNI loop.")
            }

            Log.i("Tel2What:Metrics", """
                |AnimatedMetrics:
                |- initialFrameCount: ${frames.size}
                |- finalFrameCount: $finalFrameCount
                |- initialDuration: ${frames.sumOf { it.durationMs }}ms
                |- finalQualityUsed: $usedQuality
                |- finalFpsUsed: $usedFps
                |- finalFileSize: ${outputFile.length() / 1024} KB
                |- encodeTimeMs: ${endTimeMs - startTimeMs} ms
            """.trimMargin())

            return@withContext WhatsAppStickerValidator.validateOutput(outputFile, true, config)

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Tel2What:Engine", "ProcessAnimated: Pipeline failure - ${e.message}", e)
            return@withContext StickerConversionResult.Failed("Pipeline failure: ${e.message}", e)
        } finally {
            for (f in frames) {
                if (!f.bitmap.isRecycled) f.bitmap.recycle()
            }
        }
    }
}
