package app.gamenative.utils

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ExtraDriversTest {
    private lateinit var server: MockWebServer
    private lateinit var dir: File
    private val client = OkHttpClient()
    private val payload = ByteArray(200_000) { (it % 251).toByte() }
    private val payloadSha = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        dir = Files.createTempDirectory("extradrivers").toFile()
    }

    @After
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    @Test
    fun builtInDriversAreHttpsWithChecksums() {
        assertTrue(ExtraDrivers.drivers.isNotEmpty())
        ExtraDrivers.drivers.values.forEach {
            assertTrue(ExtraDrivers.isDirectUrl(it.url))
            assertTrue(it.sha256.matches(Regex("[0-9a-f]{64}")))
            assertEquals(it.sha256, ExtraDrivers.sha256For(it.url))
        }
        assertEquals(ExtraDrivers.drivers.keys, ExtraDrivers.manifestEntries.keys)
    }

    @Test
    fun onlineManifestNamesAreNotDirectUrls() {
        assertFalse(ExtraDrivers.isDirectUrl("turnip_v26.0.0_R8.zip"))
        assertEquals("Turnip-Duo-v5.1.zip", ExtraDrivers.fileNameFor("https://example.com/a/b/Turnip-Duo-v5.1.zip"))
    }

    @Test
    fun downloadKeepsFileWhenChecksumMatches() {
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))
        val dest = File(dir, "driver.zip")
        var last = 0f
        ExtraDrivers.download(server.url("/driver.zip").toString(), dest, payloadSha, client) { last = it }
        assertArrayEquals(payload, dest.readBytes())
        assertEquals(1f, last, 0.0001f)
        assertFalse(File(dest.path + ".part").exists())
    }

    @Test
    fun downloadRejectsChecksumMismatch() {
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))
        val dest = File(dir, "driver.zip")
        try {
            ExtraDrivers.download(server.url("/driver.zip").toString(), dest, "0".repeat(64), client) {}
            fail("expected a checksum failure")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("Checksum"))
        }
        assertFalse(dest.exists())
        assertFalse(File(dest.path + ".part").exists())
    }

    @Test
    fun downloadFailsOnHttpError() {
        server.enqueue(MockResponse().setResponseCode(404))
        val dest = File(dir, "driver.zip")
        try {
            ExtraDrivers.download(server.url("/missing.zip").toString(), dest, null, client) {}
            fail("expected an HTTP failure")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("404"))
        }
        assertFalse(dest.exists())
    }
}
