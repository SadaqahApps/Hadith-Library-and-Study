package com.sadaqahapps.hadithlibrary.data.kg.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Random-access byte source that fetches ONLY requested byte ranges from a SQLite file
 * without downloading the complete database.
 */
interface ByteRangeSource {
    val totalSizeBytes: Long
    val bytesFetched: Long
    val requestCount: Int

    suspend fun ensureInitialized(): Long
    suspend fun readRange(startInclusive: Long, endInclusive: Long): ByteArray
    fun resetStats()
}

/**
 * Native HTTPS Range client (`Range: bytes=start-end` -> `206 Partial Content`)
 * for Hugging Face Hub LFS / Xet CDN URLs.
 *
 * Refuses HTTP `200 OK` full-file responses so it never accidentally downloads a multi-GB file.
 */
class HttpByteRangeSource(
    private val initialUrl: String,
    private val maxRedirects: Int = 5,
    private val urlCacheTtlMs: Long = 4 * 60 * 1000L
) : ByteRangeSource {

    @Volatile
    private var resolvedUrl: String? = null

    @Volatile
    private var resolvedAtMs: Long = 0L

    @Volatile
    private var remoteTotalBytes: Long = -1L

    private val fetchedBytesCounter = AtomicLong(0L)
    private val requestCounter = AtomicInteger(0)

    override val totalSizeBytes: Long
        get() = remoteTotalBytes

    override val bytesFetched: Long
        get() = fetchedBytesCounter.get()

    override val requestCount: Int
        get() = requestCounter.get()

    override fun resetStats() {
        fetchedBytesCounter.set(0L)
        requestCounter.set(0)
    }

    override suspend fun ensureInitialized(): Long = withContext(Dispatchers.IO) {
        if (remoteTotalBytes > 0 && resolvedUrl != null && !isResolvedUrlExpired()) {
            return@withContext remoteTotalBytes
        }
        // Probe bytes 0..99 (SQLite header) directly to verify Range support AND follow redirects in one round trip.
        val probe = readRangeInternal(0L, 99L, forceRefreshUrl = true)
        if (probe.size < 16) {
            throw IllegalStateException("Remote server returned too few bytes (${probe.size}) for SQLite header.")
        }
        remoteTotalBytes
    }

    override suspend fun readRange(startInclusive: Long, endInclusive: Long): ByteArray =
        withContext(Dispatchers.IO) {
            require(startInclusive >= 0L && endInclusive >= startInclusive) {
                "Invalid byte range: $startInclusive..$endInclusive"
            }
            readRangeInternal(startInclusive, endInclusive, forceRefreshUrl = false)
        }

    private fun isResolvedUrlExpired(): Boolean =
        (System.currentTimeMillis() - resolvedAtMs) > urlCacheTtlMs

    private fun readRangeInternal(
        startInclusive: Long,
        endInclusive: Long,
        forceRefreshUrl: Boolean
    ): ByteArray {
        var attempt = 0
        var lastError: Exception? = null

        while (attempt < 2) {
            val useInitial = forceRefreshUrl || resolvedUrl == null || isResolvedUrlExpired() || attempt > 0
            val startTarget = if (useInitial) initialUrl else resolvedUrl!!
            try {
                return executeRangeRequest(startTarget, startInclusive, endInclusive)
            } catch (e: SignedUrlExpiredException) {
                lastError = e
                resolvedUrl = null
                attempt++
            }
        }
        throw lastError ?: IllegalStateException("Unable to fetch remote byte range.")
    }

    private fun executeRangeRequest(
        startUrl: String,
        startInclusive: Long,
        endInclusive: Long
    ): ByteArray {
        var currentUrl = startUrl
        for (hop in 0..maxRedirects) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw IllegalStateException("Only HTTPS URLs are permitted for online Hadith KG access.")
            }

            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 25_000
                requestMethod = "GET"
                setRequestProperty("Range", "bytes=$startInclusive-$endInclusive")
                setRequestProperty("Accept-Encoding", "identity")
            }

            try {
                conn.connect()
                val code = conn.responseCode

                if (code in REDIRECT_CODES) {
                    val location = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirect (HTTP $code) missing Location header.")
                    currentUrl = URL(parsed, location).toString()
                    continue
                }

                if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                    // Signed CDN URL may have expired; signal caller to re-resolve from Hugging Face.
                    if (currentUrl != initialUrl) {
                        throw SignedUrlExpiredException("Remote CDN link expired (HTTP $code).")
                    }
                    throw IllegalStateException("Remote server refused access (HTTP $code).")
                }

                if (code == HttpURLConnection.HTTP_OK) {
                    throw IllegalStateException(
                        "Server returned full file (HTTP 200) instead of partial content (HTTP 206). " +
                            "Aborted immediately to avoid downloading the entire database."
                    )
                }

                if (code != HttpURLConnection.HTTP_PARTIAL) {
                    throw IllegalStateException("HTTP Range request failed with status $code.")
                }

                // Cache final resolved CDN URL so subsequent B-tree page reads skip redirect hops.
                resolvedUrl = currentUrl
                resolvedAtMs = System.currentTimeMillis()

                parseTotalBytesFromContentRange(conn.getHeaderField("Content-Range"))?.let { total ->
                    remoteTotalBytes = total
                }

                val expectedLen = (endInclusive - startInclusive + 1L).coerceAtLeast(0L).toInt()
                val output = ByteArrayOutputStream(expectedLen.coerceAtMost(256 * 1024))
                conn.inputStream.use { input ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                }
                val result = output.toByteArray()
                fetchedBytesCounter.addAndGet(result.size.toLong())
                requestCounter.incrementAndGet()
                return result
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("Too many redirects while accessing remote Hadith KG database.")
    }

    private fun parseTotalBytesFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slash = header.lastIndexOf('/')
        if (slash < 0 || slash == header.lastIndex) return null
        val totalPart = header.substring(slash + 1).trim()
        return if (totalPart == "*") null else totalPart.toLongOrNull()
    }

    private class SignedUrlExpiredException(message: String) : Exception(message)

    companion object {
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}

/**
 * Local random-access byte source backed by a file (used for unit tests verifying the
 * pure-Kotlin SQLite3 B-tree reader against real SQLite database files).
 */
class FileByteRangeSource(private val file: File) : ByteRangeSource {
    private val fetchedBytesCounter = AtomicLong(0L)
    private val requestCounter = AtomicInteger(0)

    override val totalSizeBytes: Long
        get() = file.length()

    override val bytesFetched: Long
        get() = fetchedBytesCounter.get()

    override val requestCount: Int
        get() = requestCounter.get()

    override suspend fun ensureInitialized(): Long = withContext(Dispatchers.IO) {
        require(file.exists() && file.canRead()) { "File not readable: ${file.absolutePath}" }
        file.length()
    }

    override suspend fun readRange(startInclusive: Long, endInclusive: Long): ByteArray =
        withContext(Dispatchers.IO) {
            RandomAccessFile(file, "r").use { raf ->
                val maxEnd = (raf.length() - 1L).coerceAtLeast(0L)
                val clampedEnd = endInclusive.coerceAtMost(maxEnd)
                val len = (clampedEnd - startInclusive + 1L).coerceAtLeast(0L).toInt()
                val buf = ByteArray(len)
                raf.seek(startInclusive)
                var readTotal = 0
                while (readTotal < len) {
                    val r = raf.read(buf, readTotal, len - readTotal)
                    if (r <= 0) break
                    readTotal += r
                }
                val out = if (readTotal == buf.size) buf else buf.copyOf(readTotal)
                fetchedBytesCounter.addAndGet(out.size.toLong())
                requestCounter.incrementAndGet()
                out
            }
        }

    override fun resetStats() {
        fetchedBytesCounter.set(0L)
        requestCounter.set(0)
    }
}
