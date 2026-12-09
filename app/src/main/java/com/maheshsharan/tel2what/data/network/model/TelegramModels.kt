package com.maheshsharan.tel2what.data.network.model

import org.json.JSONException
import org.json.JSONObject

/** A Telegram thumbnail; only its file id is needed for the pack preview. */
data class PhotoSize(val fileId: String)

data class TelegramSticker(
    val fileId: String,
    /** Stable across bots and time; also used as the converted file's name. */
    val fileUniqueId: String,
    val isAnimated: Boolean,
    val isVideo: Boolean,
    val emoji: String? = null,
    val thumbnail: PhotoSize? = null
)

data class TelegramStickerSet(
    val name: String,
    val title: String,
    val stickers: List<TelegramSticker>,
    val thumbnail: PhotoSize? = null
)

val TelegramStickerSet.previewFileId: String?
    get() = thumbnail?.fileId
        ?: stickers.firstOrNull()?.thumbnail?.fileId
        // A raw sticker file is only usable as a preview when it is a still image (not TGS/WebM).
        ?: stickers.firstOrNull { !it.isAnimated && !it.isVideo }?.fileId

object TelegramResponseParser {

    // file_unique_id becomes a file name, so only accept Telegram's URL-safe alphabet.
    private val SAFE_ID = Regex("^[A-Za-z0-9_-]{1,128}$")

    fun parseStickerSet(json: String): TelegramStickerSet? = try {
        val root = JSONObject(json)
        if (!root.optBoolean("ok")) {
            null
        } else {
            val result = root.getJSONObject("result")
            val array = result.optJSONArray("stickers")
            val stickers = (0 until (array?.length() ?: 0)).mapNotNull { i ->
                val obj = array!!.getJSONObject(i)
                val fileId = obj.text("file_id")
                val uniqueId = obj.text("file_unique_id")
                if (fileId == null || uniqueId == null || !SAFE_ID.matches(uniqueId)) {
                    null
                } else {
                    TelegramSticker(
                        fileId = fileId,
                        fileUniqueId = uniqueId,
                        isAnimated = obj.optBoolean("is_animated"),
                        isVideo = obj.optBoolean("is_video"),
                        emoji = obj.text("emoji"),
                        thumbnail = obj.photo("thumbnail") ?: obj.photo("thumb")
                    )
                }
            }
            TelegramStickerSet(
                name = result.optString("name"),
                title = result.optString("title"),
                stickers = stickers,
                thumbnail = result.photo("thumbnail") ?: result.photo("thumb") // "thumb" is the pre-6.6 name
            )
        }
    } catch (e: JSONException) {
        null
    }

    fun parseFilePath(json: String): String? = try {
        val root = JSONObject(json)
        if (root.optBoolean("ok")) root.getJSONObject("result").text("file_path") else null
    } catch (e: JSONException) {
        null
    }

    /** A non-blank string value, or null when missing, JSON null or blank. */
    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONObject.photo(key: String): PhotoSize? =
        optJSONObject(key)?.text("file_id")?.let { PhotoSize(it) }
}
