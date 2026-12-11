package com.maheshsharan.tel2what.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "stickers",
    foreignKeys = [
        ForeignKey(
            entity = StickerPackEntity::class,
            parentColumns = ["identifier"],
            childColumns = ["packId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["packId"]), Index(value = ["exportPackId"])]
)
data class StickerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packId: String,
    val imageFile: String,
    val emojis: String, // Comma-separated emojis
    val accessibilityText: String,
    val status: String, // DOWNLOADING, CONVERTING, READY, FAILED
    val isSelected: Boolean = false,
    val isAnimated: Boolean = false,
    /** Identifier of the child export batch this sticker is assigned to, or null if not yet assigned. */
    val exportPackId: String? = null
)
