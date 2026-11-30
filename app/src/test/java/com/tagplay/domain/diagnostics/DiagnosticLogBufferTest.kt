package com.tagplay.domain.diagnostics

import com.tagplay.domain.config.LogLevel
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiagnosticLogBufferTest {
    @Test
    fun `respects ring buffer capacity and evicts oldest entries`() {
        var tick = 1L
        val buffer = DiagnosticLogBuffer(maxEntries = 3) { tick++ }
        buffer.setMinLevel(LogLevel.DEBUG)

        for (i in 1..5) {
            buffer.record(LogLevel.INFO, "NFC", "event-$i")
        }

        val entries = buffer.snapshot()
        assertEquals(3, entries.size)
        assertEquals(listOf("event-3", "event-4", "event-5"), entries.map { it.message })
    }

    @Test
    fun `filters by log level redacts PAN-like numbers and exports text`() {
        val buffer = DiagnosticLogBuffer(maxEntries = 10) { 1000L }
        buffer.setMinLevel(LogLevel.WARN)

        buffer.record(LogLevel.DEBUG, "NFC", "ignored debug")
        buffer.record(LogLevel.INFO, "NFC", "ignored info")
        buffer.record(LogLevel.WARN, "NFC", "card 4111-1111-1111-1111 blocked")
        buffer.recordError("NFC", TagPlayError.of(TagPlayErrorCode.ERR_NFC_RANDOM_UID, "uid:08A1B2C3"))

        val entries = buffer.snapshot()
        assertEquals(2, entries.size)
        assertFalse(entries[0].message.contains("4111"))
        assertTrue(entries[0].message.contains("[REDACTED]"))
        assertEquals(TagPlayErrorCode.ERR_NFC_RANDOM_UID, entries[1].errorCode)

        val exported = buffer.exportText()
        assertTrue(exported.contains("1000 WARN [NFC] card [REDACTED] blocked"))
        assertTrue(exported.contains("[ERR_NFC_RANDOM_UID]"))

        buffer.clear()
        assertTrue(buffer.snapshot().isEmpty())
    }

    @Test
    fun `rejects non-positive capacity`() {
        assertFailsWith<IllegalArgumentException> {
            DiagnosticLogBuffer(maxEntries = 0)
        }
    }
}
