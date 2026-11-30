package com.tagplay.external

import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WebhookClientTest {
    private class FakeTransport(
        private val status: Int = 200,
        private val failure: IOException? = null,
    ) : WebhookTransport {
        val calls = mutableListOf<Pair<String, Int>>()

        override fun send(
            url: String,
            timeoutMs: Int,
        ): Int {
            calls += url to timeoutMs
            failure?.let { throw it }
            return status
        }
    }

    private fun errorCode(result: Result<Unit, com.tagplay.domain.error.TagPlayError>) =
        (result as Result.Err).error.code

    @Test
    fun `valid https url is called once with 5s timeout`() =
        runTest {
            val transport = FakeTransport()
            val result = WebhookClient(transport).trigger("https://example.com/hook?x=1")
            assertIs<Result.Ok<Unit>>(result)
            assertEquals(listOf("https://example.com/hook?x=1" to 5_000), transport.calls)
        }

    @Test
    fun `unsafe urls are rejected without any network call`() =
        runTest {
            val transport = FakeTransport()
            val client = WebhookClient(transport)
            val bad =
                listOf(
                    "http://example.com/x",
                    "file:///etc/passwd",
                    "javascript:alert(1)",
                    "https://user:pw@example.com/",
                    "https://localhost/x",
                    "https://127.0.0.1/x",
                    "https://10.1.2.3/x",
                    "https://192.168.0.5/x",
                    "https://172.20.0.1/x",
                    "https://169.254.169.254/latest",
                    "https://[::1]/x",
                    "https://printer.local/x",
                    "not a url",
                    "https:///nohost",
                )
            for (url in bad) {
                assertEquals(TagPlayErrorCode.ERR_YT_INVALID_URL, errorCode(client.trigger(url)), url)
            }
            assertTrue(transport.calls.isEmpty())
        }

    @Test
    fun `private hosts can be explicitly allowed and public 172 range is not blocked`() =
        runTest {
            val transport = FakeTransport()
            assertIs<Result.Ok<Unit>>(
                WebhookClient(transport, allowPrivateHosts = true).trigger("https://192.168.1.2/x"),
            )
            assertIs<Result.Ok<Unit>>(WebhookClient(transport).trigger("https://172.32.0.1/x"))
        }

    @Test
    fun `non 2xx and io failures map to typed errors`() =
        runTest {
            assertEquals(
                TagPlayErrorCode.ERR_YT_OEMBED_FAILED,
                errorCode(WebhookClient(FakeTransport(status = 500)).trigger("https://example.com/")),
            )
            assertEquals(
                TagPlayErrorCode.ERR_YT_OFFLINE,
                errorCode(WebhookClient(FakeTransport(failure = IOException("down"))).trigger("https://example.com/")),
            )
        }
}
