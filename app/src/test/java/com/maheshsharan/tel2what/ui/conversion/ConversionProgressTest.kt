package com.maheshsharan.tel2what.ui.conversion

import org.junit.Assert.assertEquals
import org.junit.Test

class ConversionProgressTest {

    private val pack = ConversionProgress(overallTotal = 104)

    @Test
    fun `run total counts only the stickers this run converts`() {
        assertEquals(30, pack.copy(batchTotal = 30, batchCompleted = 25, overallCompleted = 25).runTotal)
        assertEquals(60, pack.copy(batchTotal = 30, batchCompleted = 5, overallCompleted = 35).runTotal)
        assertEquals(104, pack.copy(batchTotal = 104, batchCompleted = 40, overallCompleted = 40).runTotal)
    }

    @Test
    fun `run total is the whole pack before the first run`() {
        assertEquals(104, pack.runTotal)
    }

    @Test
    fun `run total is never below what is done, even if the pack shrank on Telegram`() {
        assertEquals(30, ConversionProgress(overallTotal = 29, overallCompleted = 30).runTotal)
    }
}
