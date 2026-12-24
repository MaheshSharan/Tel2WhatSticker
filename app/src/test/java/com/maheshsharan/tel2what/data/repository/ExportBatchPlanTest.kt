package com.maheshsharan.tel2what.data.repository

import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ExportBatchPlanTest {

    private val parent = pack("cats", "Cats")

    @Test
    fun `an edited batch keeps its name, author and icon when the selection is prepared again`() {
        val edited = child(1, "My cats").copy(publisher = "Asha", trayImageFile = "/tray.webp", dateAdded = 5)

        val plan = planExportBatches(parent, listOf(edited), listOf(stickers(4)), now = 100)

        assertEquals(listOf(edited), plan)
    }

    @Test
    fun `batches in WhatsApp are never reused and numbers never repeat`() {
        val added = child(1, "Cats (1)").copy(isExported = true)
        val waiting = child(2, "Mine")

        val plan = planExportBatches(parent, listOf(added, waiting), listOf(stickers(30), stickers(5)), now = 100)

        assertEquals(listOf("cats__b2", "cats__b3"), plan.map { it.identifier })
        assertEquals(listOf("Mine", "Cats (3)"), plan.map { it.name })
        assertFalse(plan.any { it.isExported })
    }

    @Test
    fun `automatic names follow the number of batches`() {
        val single = child(1, "Cats")
        assertEquals(
            listOf("Cats (1)", "Cats (2)"),
            planExportBatches(parent, listOf(single), listOf(stickers(30), stickers(5)), now = 0).map { it.name }
        )
        assertEquals(
            listOf("Cats"),
            planExportBatches(parent, listOf(child(1, "Cats (1)"), child(2, "Cats (2)")), listOf(stickers(5)), now = 0).map { it.name }
        )
    }

    private fun stickers(count: Int) = List(count) {
        StickerEntity(id = it + 1L, packId = "cats", imageFile = "", emojis = "", accessibilityText = "", status = "READY")
    }

    private fun child(number: Int, name: String) = pack("cats__b$number", name).copy(parentPackId = "cats")

    private fun pack(id: String, name: String) = StickerPackEntity(
        identifier = id, name = name, publisher = "Telegram", trayImageFile = "", publisherEmail = "",
        publisherWebsite = "", privacyPolicyWebsite = "", licenseAgreementWebsite = "", animatedStickerPack = false,
        imageDataVersion = "1", avoidCache = false, sizeBytes = 0, dateAdded = 0
    )
}
