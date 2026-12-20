package com.framewall.app.data.media

import kotlin.random.Random

/**
 * Pure Kotlin playback order strategy supporting sequential wrap-around and
 * non-repeating shuffle-bag traversal across active photos.
 */
class LoopOrderStrategy(
    private val random: Random = Random.Default,
) {
    private val bag = ArrayDeque<Int>()
    private var trackedActiveCount: Int = 0

    /**
     * Returns the next active index after [currentIndex], or `null` when `activeCount <= 1`.
     *
     * When [shuffleEnabled] is true, every enabled item is visited once before reshuffling and
     * the first item of a fresh bag is guaranteed never to repeat [currentIndex].
     */
    fun nextIndex(
        activeCount: Int,
        currentIndex: Int,
        shuffleEnabled: Boolean,
    ): Int? {
        if (activeCount <= 1) {
            bag.clear()
            trackedActiveCount = activeCount
            return null
        }

        val safeCurrent = ((currentIndex % activeCount) + activeCount) % activeCount
        if (!shuffleEnabled) {
            bag.clear()
            trackedActiveCount = activeCount
            return (safeCurrent + 1) % activeCount
        }

        if (trackedActiveCount != activeCount) {
            bag.clear()
            trackedActiveCount = activeCount
        }

        if (bag.isEmpty()) {
            refillBag(activeCount = activeCount, avoidFirst = safeCurrent)
        }

        var next = bag.removeFirst()
        if (next == safeCurrent) {
            if (bag.isEmpty()) {
                refillBag(activeCount = activeCount, avoidFirst = safeCurrent)
            }
            val replacement = bag.removeFirst()
            bag.addLast(next)
            next = replacement
        }
        return next
    }

    fun reset() {
        bag.clear()
        trackedActiveCount = 0
    }

    private fun refillBag(activeCount: Int, avoidFirst: Int) {
        val candidates = MutableList(activeCount) { it }
        candidates.shuffle(random)
        if (candidates.size > 1 && candidates.first() == avoidFirst) {
            val swapIndex = 1 + random.nextInt(candidates.size - 1)
            val temp = candidates[0]
            candidates[0] = candidates[swapIndex]
            candidates[swapIndex] = temp
        }
        bag.addAll(candidates)
    }
}
