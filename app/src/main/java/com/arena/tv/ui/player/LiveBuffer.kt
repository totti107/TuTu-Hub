package com.arena.tv.ui.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile

/**
 * Live pause / rewind for TS channels: one connection downloads the channel into a rolling loop of 2 MB pieces
 * (on storage, or in memory when storage is short) and the player reads from that loop. The loop never grows past
 * [maxBytes]: the oldest piece is dropped as new ones arrive, and everything is deleted on [close].
 */
class LiveBuffer(
    private val http: OkHttpClient,
    private val url: String,
    private val userAgent: String?,
    private val referrer: String?,
    /** Folder for the pieces; null = keep them in memory. */
    private val dir: File?,
    val maxBytes: Long,
) {
    /** The player asked for something older than the loop still holds (paused for too long). */
    class BehindException : IOException("Paused longer than the live buffer")

    private val chunk = 2L shl 20
    private val lock = Object()
    private val memory = HashMap<Long, ByteArray>()
    @Volatile var start = 0L; private set
    @Volatile var end = 0L; private set
    @Volatile private var closed = false
    @Volatile private var failure: IOException? = null
    /** Where the player is reading (bytes); the picture on screen is a little before it. */
    @Volatile var readPos = 0L
    /** Average download speed (bytes per second) — the channel's bitrate. */
    @Volatile var rate = 0.0; private set
    private val began = System.currentTimeMillis()
    private val writer = Thread(::download, "live-buffer").apply { isDaemon = true }

    init { dir?.let { it.deleteRecursively(); it.mkdirs() }; writer.start() }

    private fun file(i: Long) = File(dir, "$i.ts")

    private fun download() {
        var fails = 0
        while (!closed) {
            try {
                val b = Request.Builder().url(url).header("User-Agent", userAgent?.ifBlank { null } ?: "Mozilla/5.0 (Linux; Android) TuTuTV/1.0")
                referrer?.let { b.header("Referer", it) }
                http.newCall(b.build()).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("The provider refused the stream (HTTP ${r.code})")
                    val input = r.body?.byteStream() ?: throw IOException("Empty stream")
                    val buf = ByteArray(64 * 1024)
                    while (!closed) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (n > 0) { append(buf, n); fails = 0 }
                    }
                }
            } catch (e: IOException) {
                if (closed) break
                // A few failed connections with nothing received: give up (the player falls back to normal playback).
                if (++fails >= 4 && end == 0L) { synchronized(lock) { failure = e; lock.notifyAll() }; break }
            }
            if (!closed) Thread.sleep(minOf(5_000L, 700L * (fails + 1)))
        }
    }

    private fun append(data: ByteArray, n: Int) {
        var off = 0
        while (off < n) {
            val idx = end / chunk
            val inChunk = (end % chunk).toInt()
            val take = minOf(n - off, (chunk - inChunk).toInt())
            if (dir == null) {
                val arr = memory.getOrPut(idx) { ByteArray(chunk.toInt()) }
                System.arraycopy(data, off, arr, inChunk, take)
            } else {
                RandomAccessFile(file(idx), "rw").use { it.seek(inChunk.toLong()); it.write(data, off, take) }
            }
            off += take
            synchronized(lock) {
                end += take
                // Keep the loop at its size: drop whole pieces from the old end.
                while (end - start > maxBytes) {
                    val old = start / chunk
                    if (dir == null) memory.remove(old) else file(old).delete()
                    start = (old + 1) * chunk
                }
                lock.notifyAll()
            }
        }
        val secs = (System.currentTimeMillis() - began) / 1000.0
        if (secs > 2) rate = end / secs
    }

    /** Reads at [pos], waiting for new live data when the player has caught up. -1 when closed. */
    fun read(pos: Long, target: ByteArray, offset: Int, length: Int): Int {
        synchronized(lock) {
            while (pos >= end && !closed && failure == null) {
                if (Thread.interrupted()) throw InterruptedIOException()
                try { lock.wait(250) } catch (e: InterruptedException) { throw InterruptedIOException() }
            }
            failure?.let { throw it }
            if (closed) return -1
            if (pos < start) throw BehindException()
        }
        val idx = pos / chunk
        val inChunk = (pos % chunk).toInt()
        val n = minOf(length.toLong(), end - pos, chunk - inChunk).toInt()
        if (dir == null) {
            val arr = synchronized(lock) { memory[idx] } ?: throw BehindException()
            System.arraycopy(arr, inChunk, target, offset, n)
        } else {
            try { RandomAccessFile(file(idx), "r").use { it.seek(inChunk.toLong()); it.readFully(target, offset, n) } }
            catch (e: IOException) { if (pos < start) throw BehindException() else throw e }
        }
        readPos = pos + n
        return n
    }

    /** Seconds of video held now. */
    fun heldSeconds(): Int = if (rate > 0) ((end - start) / rate).toInt() else 0

    fun close() {
        closed = true
        synchronized(lock) { lock.notifyAll() }
        writer.interrupt()
        memory.clear()
        dir?.deleteRecursively()
    }

    /** Player data source reading this loop from a byte position (encoded in the URI as tutubuffer://live/<position>). */
    @UnstableApi
    inner class Source : BaseDataSource(true) {
        private var pos = 0L
        private var uri: Uri? = null
        override fun open(dataSpec: DataSpec): Long {
            uri = dataSpec.uri
            pos = (dataSpec.uri.lastPathSegment?.toLongOrNull() ?: 0L) + dataSpec.position
            transferInitializing(dataSpec); transferStarted(dataSpec)
            return C.LENGTH_UNSET.toLong()
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            val n = this@LiveBuffer.read(pos, buffer, offset, length)
            if (n < 0) return C.RESULT_END_OF_INPUT
            pos += n; bytesTransferred(n)
            return n
        }
        override fun getUri(): Uri? = uri
        override fun close() { if (uri != null) { uri = null; transferEnded() } }
    }

    @UnstableApi
    fun factory(): DataSource.Factory = DataSource.Factory { Source() }

    companion object {
        /** Loop size for the "Live pause" setting, leaving 1.5 GB free; null = memory only. */
        fun plan(cacheDir: File, setting: String): Pair<File?, Long>? {
            val minutes = setting.toIntOrNull() ?: return if (setting == "memory") null to (48L shl 20) else null
            val want = minutes * 60L * 1_250_000L // ~10 Mbit/s, a generous HD bitrate
            val free = runCatching { android.os.StatFs(cacheDir.path).availableBytes }.getOrDefault(0L) - (1536L shl 20)
            return if (free < (300L shl 20)) null to (48L shl 20) else File(cacheDir, "live-buffer") to minOf(want, free)
        }
    }
}
