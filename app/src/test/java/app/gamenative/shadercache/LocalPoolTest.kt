package app.gamenative.shadercache

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalPoolTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun name(n: Int) = "%040x".format(n)

    private fun entry(n: Int, payload: Int = 8): ByteArray {
        val header = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(payload).putInt(1).putInt(0).putInt(payload).array()
        return name(n).toByteArray(Charsets.US_ASCII) + header + ByteArray(payload) { n.toByte() }
    }

    private fun archive(file: String, vararg ids: Int): File =
        tmp.root.resolve(file).apply { writeBytes(ids.fold(FozArchive.HEADER) { acc, id -> acc + entry(id) }) }

    private fun names(file: File): List<String> = buildList { FozArchive.forEachEntry(file) { n, _, _ -> add(n) } }

    @Test
    fun createsThePoolAndSkipsEntriesItAlreadyHas() {
        val pool = tmp.root.resolve("pool/local.foz")
        assertEquals(LocalPool.Result(2, 0), LocalPool.append(pool, listOf(archive("a.foz", 1, 2)), Long.MAX_VALUE))
        assertEquals(LocalPool.Result(1, 0), LocalPool.append(pool, listOf(archive("b.foz", 2, 3)), Long.MAX_VALUE))
        assertEquals(listOf(name(1), name(2), name(3)), names(pool))
    }

    @Test
    fun duplicatesAcrossOneBatchAreAddedOnce() {
        val pool = tmp.root.resolve("local.foz")
        LocalPool.append(pool, listOf(archive("a.foz", 1, 2), archive("b.foz", 2, 1)), Long.MAX_VALUE)
        assertEquals(listOf(name(1), name(2)), names(pool))
    }

    @Test
    fun stopsGrowingAtTheLimit() {
        val pool = tmp.root.resolve("local.foz")
        val oneEntry = entry(1).size
        val limit = FozArchive.HEADER_BYTES + 2L * oneEntry
        assertEquals(LocalPool.Result(2, 2), LocalPool.append(pool, listOf(archive("a.foz", 1, 2, 3, 4)), limit))
        assertEquals(limit, pool.length())
    }

    @Test
    fun cutsOffAnEntryLeftHalfWritten() {
        val pool = archive("local.foz", 1)
        pool.appendBytes(entry(2).copyOf(20))
        LocalPool.append(pool, listOf(archive("a.foz", 3)), Long.MAX_VALUE)
        assertEquals(listOf(name(1), name(3)), names(pool))
    }

    @Test
    fun replacesAFileThatIsNotAnArchive() {
        val pool = tmp.root.resolve("local.foz").apply { writeText("not a fossilize database") }
        LocalPool.append(pool, listOf(archive("a.foz", 1)), Long.MAX_VALUE)
        assertEquals(listOf(name(1)), names(pool))
    }
}
