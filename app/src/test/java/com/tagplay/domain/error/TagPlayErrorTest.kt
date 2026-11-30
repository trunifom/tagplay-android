package com.tagplay.domain.error

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TagPlayErrorTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `error codes match schemas errors v1 contract exactly`() {
        val schemaFile = resolveRepoFile("schemas/errors.v1.schema.json")
        val root = json.parseToJsonElement(schemaFile.readText()).jsonObject
        val properties = root.getValue("properties").jsonObject

        val schemaCodes =
            properties
                .getValue("code")
                .jsonObject
                .getValue("enum")
                .jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()

        val enumCodes = TagPlayErrorCode.entries.map { it.name }.toSet()
        assertEquals(26, schemaCodes.size)
        assertEquals(schemaCodes, enumCodes)

        val schemaCategories =
            properties
                .getValue("category")
                .jsonObject
                .getValue("enum")
                .jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()

        val encodedCategories =
            ErrorCategory.entries
                .map { json.encodeToString(ErrorCategory.serializer(), it).trim('"') }
                .toSet()
        assertEquals(schemaCategories, encodedCategories)
    }

    @Test
    fun `factory populates category recoverable and message key`() {
        val error = TagPlayError.of(TagPlayErrorCode.ERR_NFC_RANDOM_UID, "uid:08A1B2C3")
        assertEquals(TagPlayErrorCode.ERR_NFC_RANDOM_UID, error.code)
        assertEquals(ErrorCategory.NFC, error.category)
        assertFalse(error.recoverable)
        assertEquals("error.nfc.random_uid", error.userMessageKey)
        assertEquals("uid:08A1B2C3", error.technicalDetail)
    }

    @Test
    fun `result combinators handle ok and err paths cleanly`() {
        var okSeen = 0
        var errSeen = 0

        val ok: DomainResult<Int> = Result.Ok(21)
        assertTrue(ok.isOk)
        assertFalse(ok.isErr)
        assertEquals(21, ok.getOrNull())
        assertNull(ok.errorOrNull())

        val doubled =
            ok
                .onOk { okSeen += it }
                .onErr { errSeen += 1 }
                .map { it * 2 }
                .flatMap { Result.Ok(it.toString()) }
                .mapError { it.copy(technicalDetail = "unused") }
        assertEquals("42", doubled.getOrNull())
        assertEquals(21, okSeen)
        assertEquals(0, errSeen)
        assertEquals("ok:42", doubled.fold(onOk = { "ok:$it" }, onErr = { "err" }))

        val err: DomainResult<Int> = Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_YT_OFFLINE))
        assertFalse(err.isOk)
        assertTrue(err.isErr)
        assertNull(err.getOrNull())
        assertEquals(TagPlayErrorCode.ERR_YT_OFFLINE, err.errorOrNull()?.code)

        val mappedErr =
            err
                .onOk { okSeen += 999 }
                .onErr { errSeen += 1 }
                .map { it * 2 }
                .flatMap { Result.Ok(it.toString()) }
                .mapError { it.copy(technicalDetail = "offline-detail") }
        assertEquals("offline-detail", mappedErr.errorOrNull()?.technicalDetail)
        assertEquals(1, errSeen)
        assertEquals(
            "err:ERR_YT_OFFLINE",
            mappedErr.fold(onOk = { "ok" }, onErr = { "err:${it.code.name}" }),
        )
    }

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.first { it.isFile }
    }
}
