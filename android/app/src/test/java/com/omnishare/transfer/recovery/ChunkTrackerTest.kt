package com.omnishare.transfer.recovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkTrackerTest {

    @Test
    fun `detects duplicates and computes exact missing indices`() {
        val tracker = ChunkTracker(totalChunks = 8, initialReceived = listOf(0, 2, 5))

        assertTrue(tracker.hasChunk(0))
        assertFalse(tracker.hasChunk(1))
        assertEquals(3, tracker.receivedCount())
        assertEquals(listOf(1, 3, 4, 6, 7), tracker.missingIndices())

        // Duplicate mark returns false and does not inflate count
        assertFalse(tracker.markReceived(2))
        assertEquals(3, tracker.receivedCount())

        // Out-of-bounds indices are safely ignored
        assertFalse(tracker.markReceived(-1))
        assertFalse(tracker.markReceived(8))

        // Filling remaining chunks completes tracker
        for (idx in listOf(1, 3, 4, 6, 7)) {
            assertTrue(tracker.markReceived(idx))
        }
        assertTrue(tracker.isComplete())
        assertEquals(emptyList<Int>(), tracker.missingIndices())
    }
}
