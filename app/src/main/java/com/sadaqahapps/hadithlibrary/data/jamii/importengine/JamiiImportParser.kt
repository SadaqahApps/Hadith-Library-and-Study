package com.sadaqahapps.hadithlibrary.data.jamii.importengine

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.File
import java.io.PushbackReader
import java.io.Reader
import java.io.StringReader
import java.security.MessageDigest

/**
 * Memory-bounded streaming parser for local Al-Jāmiʿ JSON and JSONL import sources.
 *
 * - JSONL: streams line-by-line, skipping blank lines, isolating malformed lines as [JamiiRecordError].
 * - JSON: streams one balanced JSON object at a time from either a top-level array (`[...]`),
 *   an envelope object (`{ "records": [...] }`), or a single narrator object (`{ "jamiiRawiId": ... }`).
 * - Never normalizes or mutates original Arabic strings inside parsed DTOs.
 */
class JamiiImportParser(
    private val json: Json = defaultJson
) {

    suspend fun parseString(
        content: String,
        format: JamiiImportFormat = JamiiImportFormat.AUTO,
        onItem: suspend (JamiiParsedItem) -> Boolean
    ) {
        StringReader(content).use { reader ->
            parseReader(reader, format, onItem)
        }
    }

    suspend fun parseFile(
        file: File,
        format: JamiiImportFormat = JamiiImportFormat.AUTO,
        onItem: suspend (JamiiParsedItem) -> Boolean
    ) {
        val resolvedFormat = when (format) {
            JamiiImportFormat.AUTO -> inferFormatFromFileName(file.name)
            else -> format
        }
        file.bufferedReader(Charsets.UTF_8).use { reader ->
            parseReader(reader, resolvedFormat, onItem)
        }
    }

    /**
     * Streams parsed items from [reader] into [onItem].
     * Returning `false` from [onItem] stops parsing cleanly (used for cancellation / stop-after limits).
     */
    suspend fun parseReader(
        reader: Reader,
        format: JamiiImportFormat = JamiiImportFormat.AUTO,
        onItem: suspend (JamiiParsedItem) -> Boolean
    ) {
        val buffered = if (reader is BufferedReader) reader else BufferedReader(reader, DEFAULT_BUFFER_SIZE)
        val pushback = PushbackReader(buffered, SNIFF_BUFFER_SIZE)
        val firstNonWhitespace = peekFirstNonWhitespaceSkippingBom(pushback)
            ?: return // Empty input

        val effectiveFormat = when (format) {
            JamiiImportFormat.JSON -> JamiiImportFormat.JSON
            JamiiImportFormat.JSONL -> JamiiImportFormat.JSONL
            JamiiImportFormat.AUTO -> {
                if (firstNonWhitespace == '[') JamiiImportFormat.JSON
                else sniffObjectOrJsonl(pushback)
            }
        }

        when (effectiveFormat) {
            JamiiImportFormat.JSONL -> parseJsonLines(BufferedReader(pushback, DEFAULT_BUFFER_SIZE), onItem)
            JamiiImportFormat.JSON,
            JamiiImportFormat.AUTO -> parseJsonStream(pushback, onItem)
        }
    }

    private suspend fun parseJsonLines(
        reader: BufferedReader,
        onItem: suspend (JamiiParsedItem) -> Boolean
    ) {
        var lineNumber = 0L
        var recordIndex = 0L
        while (true) {
            val rawLine = reader.readLine() ?: break
            lineNumber++
            val trimmed = rawLine.trim().trimStart('\uFEFF')
            if (trimmed.isEmpty()) continue

            val currentIndex = recordIndex++
            val item = decodeSingleRecord(
                rawJson = trimmed,
                recordIndex = currentIndex,
                lineNumber = lineNumber
            )
            if (!onItem(item)) break
        }
    }

    private suspend fun parseJsonStream(
        reader: PushbackReader,
        onItem: suspend (JamiiParsedItem) -> Boolean
    ) {
        val tracker = LineTrackingReader(reader)
        val first = skipWhitespaceAndBom(tracker) ?: return
        when (first) {
            '[' -> parseJsonArrayObjects(tracker, onItem)
            '{' -> parseTopLevelJsonObject(tracker, onItem)
            else -> {
                val preview = readUpTo(tracker, 120, first)
                onItem(
                    JamiiParsedItem.ParseFailure(
                        recordIndex = 0L,
                        lineNumber = tracker.currentLine,
                        error = JamiiRecordError(
                            recordIndex = 0L,
                            lineNumber = tracker.currentLine,
                            stage = JamiiErrorStage.PARSE,
                            reason = "Expected '[' or '{' at start of JSON input, found '$first'",
                            rawPreview = preview
                        )
                    )
                )
            }
        }
    }

    private suspend fun parseJsonArrayObjects(
        tracker: LineTrackingReader,
        onItem: suspend (JamiiParsedItem) -> Boolean
    ) {
        var recordIndex = 0L
        while (true) {
            val ch = skipWhitespace(tracker) ?: break
            if (ch == ']') break
            if (ch == ',') continue

            val startLine = tracker.currentLine
            val currentIndex = recordIndex++

            val item = if (ch == '{') {
                val rawObj = readBalancedJsonValue(tracker, '{')
                if (rawObj == null) {
                    JamiiParsedItem.ParseFailure(
                        recordIndex = currentIndex,
                        lineNumber = startLine,
                        error = JamiiRecordError(
                            recordIndex = currentIndex,
                            lineNumber = startLine,
                            stage = JamiiErrorStage.PARSE,
                            reason = "Unterminated JSON object in array"
                        )
                    )
                } else {
                    decodeSingleRecord(rawObj, currentIndex, startLine)
                }
            } else {
                val rawVal = readBalancedOrTokenValue(tracker, ch)
                JamiiParsedItem.ParseFailure(
                    recordIndex = currentIndex,
                    lineNumber = startLine,
                    error = JamiiRecordError(
                        recordIndex = currentIndex,
                        lineNumber = startLine,
                        stage = JamiiErrorStage.PARSE,
                        reason = "Expected JSON object element in array",
                        rawPreview = rawVal.take(160)
                    )
                )
            }

            if (!onItem(item)) break
        }
    }

    private suspend fun parseTopLevelJsonObject(
        tracker: LineTrackingReader,
        onItem: suspend (JamiiParsedItem) -> Boolean
    ) {
        val startLine = tracker.currentLine
        // Stream envelope objects key-by-key so large { "records": [ ... ] } never loads into RAM
        var sawAnyKey = false
        var sawRecordsArray = false
        val collectedSingleObject = StringBuilder("{")
        var fallbackNeeded = false

        while (true) {
            val ch = skipWhitespace(tracker) ?: break
            if (ch == '}') {
                collectedSingleObject.append('}')
                break
            }
            if (ch == ',') {
                if (!sawRecordsArray) collectedSingleObject.append(',')
                continue
            }
            if (ch != '"') {
                fallbackNeeded = true
                collectedSingleObject.append(ch)
                break
            }

            sawAnyKey = true
            val key = readJsonStringUnescaped(tracker)
            val colon = skipWhitespace(tracker)
            if (colon != ':') {
                onItem(
                    JamiiParsedItem.ParseFailure(
                        recordIndex = 0L,
                        lineNumber = tracker.currentLine,
                        error = JamiiRecordError(
                            recordIndex = 0L,
                            lineNumber = tracker.currentLine,
                            stage = JamiiErrorStage.PARSE,
                            reason = "Expected ':' after JSON key '$key'"
                        )
                    )
                )
                return
            }

            val valueStart = skipWhitespace(tracker) ?: break
            if (key == "records" && valueStart == '[') {
                sawRecordsArray = true
                parseJsonArrayObjects(tracker, onItem)
                // Consume remaining trailing keys gracefully without allocating them
                consumeRemainderOfObject(tracker)
                return
            } else {
                // Capture non-records key/value in case this is a single narrator object
                val rawValue = readBalancedOrTokenValue(tracker, valueStart)
                if (!sawRecordsArray && collectedSingleObject.length < MAX_SINGLE_OBJECT_CAPTURE_CHARS) {
                    collectedSingleObject.append('"').append(escapeJsonString(key)).append("\":").append(rawValue)
                } else {
                    fallbackNeeded = true
                }
            }
        }

        if (!sawAnyKey || sawRecordsArray) return

        if (fallbackNeeded) {
            onItem(
                JamiiParsedItem.ParseFailure(
                    recordIndex = 0L,
                    lineNumber = startLine,
                    error = JamiiRecordError(
                        recordIndex = 0L,
                        lineNumber = startLine,
                        stage = JamiiErrorStage.PARSE,
                        reason = "JSON object exceeded single-record buffer limit without a 'records' array"
                    )
                )
            )
            return
        }

        val item = decodeSingleRecord(collectedSingleObject.toString(), recordIndex = 0L, lineNumber = startLine)
        onItem(item)
    }

    private fun consumeRemainderOfObject(tracker: LineTrackingReader) {
        var depth = 1
        var inString = false
        var escaped = false
        while (depth > 0) {
            val ch = tracker.readChar() ?: return
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> depth--
                }
            }
        }
    }

    private fun decodeSingleRecord(
        rawJson: String,
        recordIndex: Long,
        lineNumber: Long?
    ): JamiiParsedItem {
        return try {
            val record = json.decodeFromString(JamiiNarratorImportRecord.serializer(), rawJson)
            JamiiParsedItem.ValidRecord(
                recordIndex = recordIndex,
                lineNumber = lineNumber,
                record = record
            )
        } catch (ex: SerializationException) {
            JamiiParsedItem.ParseFailure(
                recordIndex = recordIndex,
                lineNumber = lineNumber,
                error = JamiiRecordError(
                    recordIndex = recordIndex,
                    lineNumber = lineNumber,
                    stage = JamiiErrorStage.PARSE,
                    reason = ex.message ?: "Malformed JSON record",
                    rawPreview = rawJson.take(160)
                )
            )
        } catch (ex: IllegalArgumentException) {
            JamiiParsedItem.ParseFailure(
                recordIndex = recordIndex,
                lineNumber = lineNumber,
                error = JamiiRecordError(
                    recordIndex = recordIndex,
                    lineNumber = lineNumber,
                    stage = JamiiErrorStage.PARSE,
                    reason = ex.message ?: "Invalid record structure",
                    rawPreview = rawJson.take(160)
                )
            )
        }
    }

    private fun peekFirstNonWhitespaceSkippingBom(reader: PushbackReader): Char? {
        val readBuf = ArrayList<Char>(16)
        while (readBuf.size < SNIFF_BUFFER_SIZE) {
            val code = reader.read()
            if (code == -1) return null
            val ch = code.toChar()
            readBuf.add(ch)
            if (ch == '\uFEFF' || ch.isWhitespace()) continue
            for (i in readBuf.indices.reversed()) {
                reader.unread(readBuf[i].code)
            }
            return ch
        }
        return null
    }

    /**
     * When AUTO format starts with '{', distinguish JSONL (multiple line-delimited objects)
     * from a single JSON object or `{ "records": [...] }` envelope.
     */
    private fun sniffObjectOrJsonl(reader: PushbackReader): JamiiImportFormat {
        val buf = CharArray(SNIFF_BUFFER_SIZE)
        val count = reader.read(buf, 0, buf.size)
        if (count <= 0) return JamiiImportFormat.JSON
        val sample = String(buf, 0, count)
        reader.unread(buf, 0, count)

        val firstLineEnd = sample.indexOf('\n')
        if (firstLineEnd >= 0) {
            val afterNewline = sample.substring(firstLineEnd + 1).trimStart()
            if (afterNewline.startsWith("{")) {
                return JamiiImportFormat.JSONL
            }
            // Multi-line pretty-printed JSON object or envelope (e.g. "{\n  \"records\": ...")
            if (afterNewline.startsWith("\"") || afterNewline.startsWith("}")) {
                return JamiiImportFormat.JSON
            }
        }
        return if (sample.contains("\"records\"")) {
            JamiiImportFormat.JSON
        } else {
            JamiiImportFormat.JSONL
        }
    }

    private fun skipWhitespaceAndBom(tracker: LineTrackingReader): Char? {
        while (true) {
            val ch = tracker.readChar() ?: return null
            if (ch == '\uFEFF' || ch.isWhitespace()) continue
            return ch
        }
    }

    private fun skipWhitespace(tracker: LineTrackingReader): Char? {
        while (true) {
            val ch = tracker.readChar() ?: return null
            if (ch.isWhitespace()) continue
            return ch
        }
    }

    private fun readBalancedJsonValue(tracker: LineTrackingReader, openChar: Char): String? {
        val closeChar = if (openChar == '{') '}' else ']'
        val sb = StringBuilder()
        sb.append(openChar)
        var depth = 1
        var inString = false
        var escaped = false

        while (depth > 0) {
            val ch = tracker.readChar() ?: return null
            sb.append(ch)
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    openChar -> depth++
                    closeChar -> depth--
                }
            }
        }
        return sb.toString()
    }

    private fun readBalancedOrTokenValue(tracker: LineTrackingReader, first: Char): String {
        return when (first) {
            '{' -> readBalancedJsonValue(tracker, '{') ?: "{"
            '[' -> readBalancedJsonValue(tracker, '[') ?: "["
            '"' -> {
                val sb = StringBuilder("\"")
                var escaped = false
                while (true) {
                    val ch = tracker.readChar() ?: break
                    sb.append(ch)
                    if (escaped) {
                        escaped = false
                    } else if (ch == '\\') {
                        escaped = true
                    } else if (ch == '"') {
                        break
                    }
                }
                sb.toString()
            }
            else -> {
                val sb = StringBuilder()
                sb.append(first)
                while (true) {
                    val ch = tracker.readChar() ?: break
                    if (ch == ',' || ch == '}' || ch == ']' || ch.isWhitespace()) {
                        tracker.unread(ch)
                        break
                    }
                    sb.append(ch)
                }
                sb.toString()
            }
        }
    }

    private fun readJsonStringUnescaped(tracker: LineTrackingReader): String {
        val sb = StringBuilder()
        var escaped = false
        while (true) {
            val ch = tracker.readChar() ?: break
            if (escaped) {
                when (ch) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        val hex = CharArray(4)
                        var ok = true
                        for (i in 0 until 4) {
                            val h = tracker.readChar()
                            if (h == null) {
                                ok = false
                                break
                            }
                            hex[i] = h
                        }
                        if (ok) {
                            val code = String(hex).toIntOrNull(16)
                            if (code != null) sb.append(code.toChar())
                        }
                    }
                    else -> sb.append(ch)
                }
                escaped = false
            } else if (ch == '\\') {
                escaped = true
            } else if (ch == '"') {
                break
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun readUpTo(tracker: LineTrackingReader, maxChars: Int, first: Char): String {
        val sb = StringBuilder().append(first)
        while (sb.length < maxChars) {
            val ch = tracker.readChar() ?: break
            sb.append(ch)
        }
        return sb.toString()
    }

    private fun escapeJsonString(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private class LineTrackingReader(private val delegate: PushbackReader) {
        var currentLine: Long = 1L
            private set

        fun readChar(): Char? {
            val code = delegate.read()
            if (code == -1) return null
            val ch = code.toChar()
            if (ch == '\n') currentLine++
            return ch
        }

        fun unread(ch: Char) {
            if (ch == '\n' && currentLine > 1L) currentLine--
            delegate.unread(ch.code)
        }
    }

    companion object {
        private const val DEFAULT_BUFFER_SIZE = 16 * 1024
        private const val SNIFF_BUFFER_SIZE = 1024
        private const val MAX_SINGLE_OBJECT_CAPTURE_CHARS = 2 * 1024 * 1024

        val defaultJson: Json = Json {
            ignoreUnknownKeys = true
            isLenient = false
        }

        fun inferFormatFromFileName(fileName: String): JamiiImportFormat {
            val lower = fileName.lowercase()
            return when {
                lower.endsWith(".jsonl") || lower.endsWith(".ndjson") -> JamiiImportFormat.JSONL
                lower.endsWith(".json") -> JamiiImportFormat.JSON
                else -> JamiiImportFormat.AUTO
            }
        }

        fun computeFileSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
