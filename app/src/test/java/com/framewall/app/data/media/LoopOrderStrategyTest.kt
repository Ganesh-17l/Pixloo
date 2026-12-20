package com.framewall.app.data.media

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoopOrderStrategyTest {

    @Test
    fun `returns null when zero or one active item exists`() {
        val strategy = LoopOrderStrategy(Random(42))

        assertNull(strategy.nextIndex(activeCount = 0, currentIndex = 0, shuffleEnabled = false))
        assertNull(strategy.nextIndex(activeCount = 1, currentIndex = 0, shuffleEnabled = false))
        assertNull(strategy.nextIndex(activeCount = 0, currentIndex = 0, shuffleEnabled = true))
        assertNull(strategy.nextIndex(activeCount = 1, currentIndex = 0, shuffleEnabled = true))
    }

    @Test
    fun `sequential mode wraps cleanly around end of list`() {
        val strategy = LoopOrderStrategy(Random(42))

        assertEquals(1, strategy.nextIndex(activeCount = 4, currentIndex = 0, shuffleEnabled = false))
        assertEquals(2, strategy.nextIndex(activeCount = 4, currentIndex = 1, shuffleEnabled = false))
        assertEquals(3, strategy.nextIndex(activeCount = 4, currentIndex = 2, shuffleEnabled = false))
        assertEquals(0, strategy.nextIndex(activeCount = 4, currentIndex = 3, shuffleEnabled = false))
    }

    @Test
    fun `shuffle mode visits every item without repeating across reshuffle boundaries`() {
        val strategy = LoopOrderStrategy(Random(12345))
        val activeCount = 5
        var current = 0

        // Run 4 complete cycles (20 transitions).
        val visitedPerCycle = mutableListOf<Int>()
        repeat(20) { step ->
            val next = strategy.nextIndex(activeCount = activeCount, currentIndex = current, shuffleEnabled = true)
            requireNotNull(next)
            assertTrue(next in 0 until activeCount)
            assertNotEquals(current, next, "Step $step must not repeat index $current back-to-back")
            visitedPerCycle += next
            current = next
        }

        // Across 20 transitions we should visit all indices cleanly multiple times without back-to-back repeats.
        assertEquals(20, visitedPerCycle.size)
        assertTrue(visitedPerCycle.toSet().size == activeCount)

        // Verify single fresh-bag cycle visits every remaining index + wraps cleanly on a small set.
        val freshStrategy = LoopOrderStrategy(Random(99))
        freshStrategy.reset()
        val cycleVisits = mutableSetOf<Int>()
        var cursor = 0
        repeat(4) {
            val pick = freshStrategy.nextIndex(activeCount = 4, currentIndex = cursor, shuffleEnabled = true)
            requireNotNull(pick)
            assertNotEquals(cursor, pick)
            cycleVisits += pick
            cursor = pick
        }
        assertEquals(setOf(0, 1, 2, 3), cycleVisits)
    }

    @Test
    fun `resizing activeCount resets shuffle bag safely`() {
        val strategy = LoopOrderStrategy(Random(7))
        val first = strategy.nextIndex(activeCount = 5, currentIndex = 0, shuffleEnabled = true)
        requireNotNull(first)
        assertTrue(first in 1 until 5)

        val afterResize = strategy.nextIndex(activeCount = 2, currentIndex = 1, shuffleEnabled = true)
        assertEquals(0, afterResize)
    }
}
