package com.dozelix.flotador

import com.dozelix.flotador.data.DedupKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class DedupKeyTest {

    @Test
    fun sameReadingProducesSameKeyForRetries() {
        val first = DedupKey.build(seq = 14L, uptimeMs = 18_400L, recordedAtMillis = 1_700_000_000_000L, nivel = "MEDIO")
        val retry = DedupKey.build(seq = 14L, uptimeMs = 18_400L, recordedAtMillis = 1_700_000_000_000L, nivel = "MEDIO")
        assertEquals(first, retry)
    }

    @Test
    fun rebootDoesNotCollideWithPreviousSession() {
        // El ESP32 se reinicia: seq y uptimeMs vuelven a empezar.
        val previousSession = DedupKey.build(seq = 1L, uptimeMs = 1_000L, recordedAtMillis = 1_700_000_000_000L, nivel = "MEDIO")
        val newSession = DedupKey.build(seq = 1L, uptimeMs = 1_000L, recordedAtMillis = 1_700_000_600_000L, nivel = "MEDIO")
        assertNotEquals(previousSession, newSession)
    }

    @Test
    fun legacyFramesWithoutSeqStayDeduplicated() {
        val key = DedupKey.build(seq = 0L, uptimeMs = 0L, recordedAtMillis = 1_700_000_000_000L, nivel = "SECO")
        assertEquals("rd_legacy_1700000000000_SECO", key)
    }
}
