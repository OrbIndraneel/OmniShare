package com.omnishare.transfer.recovery

import java.util.BitSet

/**
 * Tracks received chunk indices for a single transfer using a compact [BitSet].
 * Provides O(1) duplicate detection and exact missing-chunk enumeration for recovery.
 */
class ChunkTracker(
    val totalChunks: Int,
    initialReceived: Iterable<Int> = emptyList()
) {
    private val receivedBits = BitSet(totalChunks.coerceAtLeast(0))
    private var count: Int = 0

    init {
        for (idx in initialReceived) {
            if (idx in 0 until totalChunks && !receivedBits.get(idx)) {
                receivedBits.set(idx)
                count++
            }
        }
    }

    @Synchronized
    fun hasChunk(index: Int): Boolean {
        if (index !in 0 until totalChunks) return false
        return receivedBits.get(index)
    }

    /**
     * Marks [index] as received.
     * Returns true if newly recorded, or false if [index] was already stored (duplicate) or out of range.
     */
    @Synchronized
    fun markReceived(index: Int): Boolean {
        if (index !in 0 until totalChunks) return false
        if (receivedBits.get(index)) return false
        receivedBits.set(index)
        count++
        return true
    }

    @Synchronized
    fun receivedCount(): Int = count

    @Synchronized
    fun isComplete(): Boolean = count >= totalChunks

    @Synchronized
    fun missingIndices(): List<Int> {
        if (count >= totalChunks) return emptyList()
        val missing = ArrayList<Int>(totalChunks - count)
        var nextClear = receivedBits.nextClearBit(0)
        while (nextClear in 0 until totalChunks) {
            missing.add(nextClear)
            nextClear = receivedBits.nextClearBit(nextClear + 1)
        }
        return missing
    }
}
