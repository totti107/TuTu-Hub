package com.arena.tv.ui.player

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException

class LiveBufferTest {
    private val server = MockWebServer()
    private val data = ByteArray(5 * 1024 * 1024 + 123) { (it % 251).toByte() }
    private lateinit var dir: File

    @Before fun setUp() { server.start(); dir = File(System.getProperty("java.io.tmpdir"), "lb-test-${System.nanoTime()}") }
    @After fun tearDown() { server.shutdown(); dir.deleteRecursively() }

    private fun waitFor(b: LiveBuffer, bytes: Long) { val t = System.currentTimeMillis(); while (b.end < bytes && System.currentTimeMillis() - t < 10_000) Thread.sleep(20) }

    private fun check(b: LiveBuffer) {
        waitFor(b, data.size.toLong())
        assertEquals(data.size.toLong(), b.end)
        // The loop stays at its size: older pieces are gone, the newest bytes read back exactly.
        assertTrue("trimmed", b.start > 0 && b.end - b.start <= b.maxBytes)
        val pos = b.end - 3000
        val out = ByteArray(3000); var got = 0
        while (got < out.size) got += b.read(pos + got, out, got, out.size - got)
        assertArrayEquals(data.copyOfRange(pos.toInt(), data.size), out)
        try { b.read(0, ByteArray(10), 0, 10); fail("expected BehindException") } catch (e: LiveBuffer.BehindException) {}
        b.close()
        assertEquals(-1, b.read(b.end, ByteArray(10), 0, 10))
    }

    @Test fun storageLoop() {
        server.enqueue(MockResponse().setBody(Buffer().write(data)))
        val b = LiveBuffer(OkHttpClient(), server.url("/live.ts").toString(), null, null, dir, 4L shl 20)
        check(b)
        assertTrue("files deleted on close", !dir.exists())
    }

    @Test fun memoryLoop() {
        server.enqueue(MockResponse().setBody(Buffer().write(data)))
        check(LiveBuffer(OkHttpClient(), server.url("/live.ts").toString(), null, null, null, 4L shl 20))
    }

    @Test fun refusedStreamFailsInsteadOfHanging() {
        repeat(6) { server.enqueue(MockResponse().setResponseCode(403)) }
        val b = LiveBuffer(OkHttpClient(), server.url("/live.ts").toString(), null, null, null, 4L shl 20)
        try { b.read(0, ByteArray(10), 0, 10); fail("expected failure") } catch (e: IOException) { assertTrue(e !is LiveBuffer.BehindException) }
        b.close()
    }
}
