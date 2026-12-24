package com.maheshsharan.tel2what.engine

/** One encoding attempt. [relativeSize] is its typical output size compared with the first rung. */
data class Rung(val fps: Int, val quality: Int, val relativeSize: Double)

/** WhatsApp sticker limits plus our encoding targets. */
data class ConversionConfig(
    val targetWidth: Int = 512,
    val targetHeight: Int = 512,
    val maxStaticSizeBytes: Long = 100 * 1024L,
    val maxAnimatedSizeBytes: Long = 500 * 1024L,
    val maxDurationMs: Long = 10_000L,
    /** Frames are rendered at this rate; the encoder steps down only when a file is too big. */
    val targetFps: Int = 20,
    val minPackStickers: Int = 3,
    val maxPackStickers: Int = 30
) {
    /**
     * Attempts in order. Smooth and sharp first; trades a little motion before visible blockiness,
     * since dropped frames are less noticeable on stickers than artefacts.
     * Relative sizes are medians measured on real TGS packs; re-measure them if a rung changes.
     */
    val animatedLadder: List<Rung> = listOf(
        Rung(20, 82, 1.00),
        Rung(20, 68, 0.81),
        Rung(15, 72, 0.62),
        Rung(15, 56, 0.56),
        Rung(12, 60, 0.46),
        Rung(10, 50, 0.36),
        Rung(8, 40, 0.27),
        Rung(5, 25, 0.15)
    ).filter { it.fps <= targetFps }

    /**
     * First rung at or after [from] predicted to fit, knowing that rung [known] came out at [bytes].
     * Falls back to the last rung when none is.
     */
    fun nextRung(known: Int, bytes: Int, from: Int): Int {
        val firstRungBytes = bytes / animatedLadder[known].relativeSize * PREDICTION_MARGIN
        return (from until animatedLadder.size)
            .firstOrNull { firstRungBytes * animatedLadder[it].relativeSize <= maxAnimatedSizeBytes }
            ?: animatedLadder.lastIndex
    }

    private companion object {
        /** Predict 10% low: a wasted attempt costs a second, a skipped one costs sticker quality. */
        const val PREDICTION_MARGIN = 0.9
    }
}
