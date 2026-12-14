package com.winlator.core

import app.gamenative.BuildConfig
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageIdRewriteTest {
    private val old = "app.gamenative"

    @Test
    fun theAppIdIsTheSameLengthAsGameNatives() {
        assertEquals(old.length, BuildConfig.APPLICATION_ID.length)
        assertTrue(PackageIdRewrite.needed())
    }

    @Test
    fun rewritesPathsAndLinkTargets() {
        assertEquals(
            "/data/data/${BuildConfig.APPLICATION_ID}/files/imagefs/usr/lib",
            PackageIdRewrite.rewrite("/data/data/app.gamenative/files/imagefs/usr/lib"),
        )
        assertEquals("../lib/libc.so.6", PackageIdRewrite.rewrite("../lib/libc.so.6"))
    }

    @Test
    fun streamRewritesEveryMatchWhateverTheWriteSizes() {
        val random = Random(7)
        val parts = listOf(old, "app.gam", "aapp.gamenative", "x", "/data/data/", "app.gamenativ", "a", "ap", "\u0000")
        repeat(5_000) {
            val input = buildString { repeat(random.nextInt(12)) { append(parts.random(random)) } }.toByteArray(Charsets.ISO_8859_1)
            val sink = ByteArrayOutputStream()
            PackageIdRewrite.wrap(sink).use { out ->
                var i = 0
                while (i < input.size) {
                    val n = minOf(input.size - i, 1 + random.nextInt(5))
                    if (random.nextBoolean()) out.write(input, i, n) else for (j in 0 until n) out.write(input[i + j].toInt())
                    i += n
                }
            }
            val expected = String(input, Charsets.ISO_8859_1).replace(old, BuildConfig.APPLICATION_ID)
            assertEquals(expected, String(sink.toByteArray(), Charsets.ISO_8859_1))
        }
    }
}
