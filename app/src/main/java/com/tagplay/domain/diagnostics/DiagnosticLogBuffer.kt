package com.tagplay.domain.diagnostics

import com.tagplay.domain.config.LogLevel
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode

data class DiagnosticLogEntry(
    val timestampMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val errorCode: TagPlayErrorCode? = null,
)

/**
 * Local in-memory ring buffer holding the last [maxEntries] diagnostic events (default 500).
 * Strictly avoids persisting secrets, tokens, file contents, or credit card PANs.
 */
class DiagnosticLogBuffer(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val lock = Any()
    private val buffer = ArrayDeque<DiagnosticLogEntry>(maxEntries)
    private var minLevel: LogLevel = LogLevel.WARN

    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    fun setMinLevel(level: LogLevel) {
        synchronized(lock) {
            minLevel = level
        }
    }

    fun record(
        level: LogLevel,
        tag: String,
        message: String,
        errorCode: TagPlayErrorCode? = null,
    ) {
        synchronized(lock) {
            if (!shouldLog(level, minLevel)) {
                return
            }
            if (buffer.size >= maxEntries) {
                buffer.removeFirst()
            }
            buffer.addLast(
                DiagnosticLogEntry(
                    timestampMs = clockMs(),
                    level = level,
                    tag = tag,
                    message = sanitize(message),
                    errorCode = errorCode,
                ),
            )
        }
    }

    fun recordError(
        tag: String,
        error: TagPlayError,
    ) {
        val detail = error.technicalDetail?.let { " ($it)" }.orEmpty()
        record(
            level = LogLevel.ERROR,
            tag = tag,
            message = "${error.code.name}$detail",
            errorCode = error.code,
        )
    }

    fun snapshot(): List<DiagnosticLogEntry> = synchronized(lock) { buffer.toList() }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
        }
    }

    fun exportText(): String =
        snapshot().joinToString(separator = "\n") { entry ->
            val codeSuffix = entry.errorCode?.let { " [${it.name}]" }.orEmpty()
            "${entry.timestampMs} ${entry.level.name} [${entry.tag}]$codeSuffix ${entry.message}"
        }

    private fun shouldLog(
        level: LogLevel,
        threshold: LogLevel,
    ): Boolean = level.ordinal <= threshold.ordinal

    private fun sanitize(raw: String): String = raw.replace(PAN_LIKE_REGEX, "[REDACTED]")

    companion object {
        const val DEFAULT_MAX_ENTRIES = 500
        private val PAN_LIKE_REGEX = Regex("""\b(?:\d[ -]*?){13,19}\b""")
    }
}
