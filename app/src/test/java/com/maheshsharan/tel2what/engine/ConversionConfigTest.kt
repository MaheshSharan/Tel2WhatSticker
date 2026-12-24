package com.maheshsharan.tel2what.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversionConfigTest {

    private val config = ConversionConfig()
    private val last = config.animatedLadder.lastIndex

    /** KB produced by every rung, measured on a phone: vector stickers first, then video ones. */
    private val measured = listOf(
        listOf(318, 260, 196, 178, 149, 117, 86, 50),
        listOf(774, 639, 491, 449, 368, 292, 217, 121),
        listOf(1196, 976, 760, 681, 561, 440, 330, 184),
        listOf(1396, 1159, 915, 839, 645, 539, 379, 226),
        listOf(1199, 1071, 815, 773, 624, 507, 389, 226),
        listOf(1788, 1359, 1072, 921, 768, 582, 409, 203),
        // Modelled still-background clip: fewer frames save little, so the probe guesses too low.
        listOf(450, 376, 342, 306, 288, 250, 207, 146)
    )

    @Test
    fun `prediction reaches the best rung that fits in at most three attempts`() {
        for (sizes in measured) {
            val bytes = sizes.map { it * 1024 }
            val best = bytes.indexOfFirst { it <= config.maxAnimatedSizeBytes }
            var fits = last
            var tooBig = -1
            var attempts = 0
            var index = config.nextRung(last, bytes[last], from = 0)
            while (index in tooBig + 1 until fits) {
                attempts++
                if (bytes[index] <= config.maxAnimatedSizeBytes) fits = index else tooBig = index
                index = config.nextRung(index, bytes[index], from = tooBig + 1)
            }
            assertEquals("$sizes", best, fits)
            assertTrue("$sizes took $attempts attempts", attempts <= 3)
        }
    }

    @Test
    fun `falls back to the last rung when nothing is predicted to fit`() {
        assertEquals(last, config.nextRung(known = 0, bytes = 50 * 1024 * 1024, from = 1))
    }
}
