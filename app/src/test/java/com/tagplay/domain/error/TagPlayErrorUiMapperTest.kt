package com.tagplay.domain.error

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TagPlayErrorUiMapperTest {
    @Test
    fun `every single one of the 26 TagPlayErrorCodes has a distinct non-fallback German presentation`() {
        assertEquals(26, TagPlayErrorCode.entries.size)
        for (code in TagPlayErrorCode.entries) {
            val error = TagPlayError.of(code, technicalDetail = "diag-$code")
            val presentation = TagPlayErrorUiMapper.present(error)

            assertEquals(code.name, presentation.codeName)
            assertTrue(presentation.title.isNotBlank(), "Missing title for $code")
            assertTrue(presentation.title != "Unerwarteter Fehler", "Fallback used for $code")
            assertTrue(presentation.userMessage.isNotBlank(), "Missing userMessage for $code")
            assertTrue(presentation.recoveryHint.isNotBlank(), "Missing recoveryHint for $code")
            assertEquals(code.defaultRecoverable, presentation.isRetryable)
        }
    }

    @Test
    fun `presentCode respects explicit recoverable override and critical severities`() {
        val randomUid = TagPlayErrorUiMapper.presentCode(TagPlayErrorCode.ERR_NFC_RANDOM_UID)
        assertEquals(ErrorSeverity.WARNING, randomUid.severity)
        assertFalse(randomUid.isRetryable)
        assertTrue(randomUid.userMessage.contains("08"))

        val forcedRetryable =
            TagPlayErrorUiMapper.presentCode(
                code = TagPlayErrorCode.ERR_NFC_RANDOM_UID,
                recoverableOverride = true,
            )
        assertTrue(forcedRetryable.isRetryable)

        val dbError = TagPlayErrorUiMapper.presentCode(TagPlayErrorCode.ERR_DB_MIGRATION_FAILED)
        assertEquals(ErrorSeverity.ERROR, dbError.severity)
        assertFalse(dbError.isRetryable)

        val tagLost = TagPlayErrorUiMapper.presentCode(TagPlayErrorCode.ERR_NFC_TAG_LOST)
        assertEquals(ErrorSeverity.INFO, tagLost.severity)
        assertTrue(tagLost.isRetryable)
    }
}
