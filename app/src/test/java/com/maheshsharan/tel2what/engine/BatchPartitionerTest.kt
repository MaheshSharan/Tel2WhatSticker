package com.maheshsharan.tel2what.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchPartitionerTest {

    @Test
    fun `below minimum returns empty`() {
        assertEquals(emptyList<List<Int>>(), BatchPartitioner.partition(emptyList<Int>()))
        assertEquals(emptyList<List<Int>>(), BatchPartitioner.partition(listOf(1, 2)))
    }

    @Test
    fun `three to thirty stay single batch`() {
        assertEquals(listOf(listOf(1, 2, 3)), BatchPartitioner.partition(listOf(1, 2, 3)))
        val thirty = (1..30).toList()
        assertEquals(listOf(thirty), BatchPartitioner.partition(thirty))
    }

    @Test
    fun `thirty one and thirty two rebalance previous batch`() {
        val thirtyOne = BatchPartitioner.partition((1..31).toList())
        assertEquals(listOf(28, 3), thirtyOne.map { it.size })
        assertEquals((1..31).toList(), thirtyOne.flatten())

        val thirtyTwo = BatchPartitioner.partition((1..32).toList())
        assertEquals(listOf(29, 3), thirtyTwo.map { it.size })
        assertEquals((1..32).toList(), thirtyTwo.flatten())
    }

    @Test
    fun `thirty three stays thirty plus three`() {
        val result = BatchPartitioner.partition((1..33).toList())
        assertEquals(listOf(30, 3), result.map { it.size })
        assertEquals((1..33).toList(), result.flatten())
    }

    @Test
    fun `multiples and large counts satisfy bounds and preserve order`() {
        val sixty = BatchPartitioner.partition((1..60).toList())
        assertEquals(listOf(30, 30), sixty.map { it.size })

        val sixtyOne = BatchPartitioner.partition((1..61).toList())
        assertEquals(listOf(30, 28, 3), sixtyOne.map { it.size })
        assertEquals((1..61).toList(), sixtyOne.flatten())

        val oneTwenty = BatchPartitioner.partition((1..120).toList())
        assertEquals(listOf(30, 30, 30, 30), oneTwenty.map { it.size })
        assertEquals((1..120).toList(), oneTwenty.flatten())

        for (n in 3..150) {
            val parts = BatchPartitioner.partition((1..n).toList())
            assertTrue("Count $n should produce valid batch sizes", parts.all { it.size in 3..30 })
            assertEquals((1..n).toList(), parts.flatten())
        }
    }
}
