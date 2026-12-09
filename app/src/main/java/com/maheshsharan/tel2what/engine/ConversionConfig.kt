package com.maheshsharan.tel2what.engine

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
     * (fps, quality) attempts in order. Smooth and sharp first; trades a little motion before
     * visible blockiness, since dropped frames are less noticeable on stickers than artefacts.
     */
    val animatedLadder: List<Pair<Int, Int>> = listOf(
        20 to 85, 20 to 72, 15 to 75, 15 to 62, 12 to 65, 12 to 52,
        10 to 55, 10 to 42, 8 to 45, 8 to 34, 6 to 34, 5 to 25
    ).filter { it.first <= targetFps }
}
