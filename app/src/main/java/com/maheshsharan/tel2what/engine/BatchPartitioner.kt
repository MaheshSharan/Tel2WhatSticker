package com.maheshsharan.tel2what.engine

/**
 * Splits a list of selected stickers into WhatsApp-valid batches of 3..30 stickers.
 * If the final remainder would be 1 or 2 stickers, steals from the previous batch so
 * every exported WhatsApp pack meets the minimum of 3 stickers (e.g. 31 -> 28+3, 32 -> 29+3).
 */
object BatchPartitioner {

    const val MIN_STICKERS = 3
    const val MAX_STICKERS = 30

    fun <T> partition(items: List<T>): List<List<T>> {
        if (items.size < MIN_STICKERS) return emptyList()
        if (items.size <= MAX_STICKERS) return listOf(items)

        val chunks = items.chunked(MAX_STICKERS).map { it.toMutableList() }.toMutableList()
        val last = chunks.last()
        if (last.size < MIN_STICKERS) {
            val prev = chunks[chunks.lastIndex - 1]
            val borrow = MIN_STICKERS - last.size
            repeat(borrow) {
                last.add(0, prev.removeAt(prev.lastIndex))
            }
        }
        return chunks
    }
}
