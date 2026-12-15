package app.gamenative.utils

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FexCodeMapsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    // Written by FEX 2611-gn-6 on a Retroid Pocket 6 for Steam's loader: 318 blocks, 4 libraries.
    private val fixtureName = "steamclient_loader_x64.exe-74ec33596a84c560.134384505043741006.bin"

    private fun fixture(): File {
        val bytes = javaClass.classLoader!!.getResourceAsStream("fexcodemaps/$fixtureName")!!.use { it.readBytes() }
        return tmp.newFile(fixtureName).apply { writeBytes(bytes) }
    }

    @Test
    fun `a pack supports caches when it ships the offline compiler`() {
        val pack = tmp.newFolder("2611-gn-6")
        assertFalse(FexCodeMaps.packSupportsCodeCaches(pack))
        assertFalse(FexCodeMaps.packSupportsCodeCaches(null))
        File(pack, "system32").mkdirs()
        File(pack, "system32/FEXOfflineCompiler64.exe").writeBytes(ByteArray(16))
        assertTrue(FexCodeMaps.packSupportsCodeCaches(pack))
    }

    @Test
    fun `reads a real map written by FEX`() {
        val info = FexCodeMaps.readInfo(fixture())!!
        assertEquals("steamclient_loader_x64.exe", info.mainExe)
        assertEquals("74ec33596a84c560", info.mainFileId)
        assertEquals(64, info.bitness)
        assertEquals(318, info.entries)
        assertEquals(4, info.libraries)
    }

    @Test
    fun `rejects an empty or truncated map`() {
        assertNull(FexCodeMaps.readInfo(tmp.newFile("winhandler.exe-48ac2ba1b68866ae.1.bin")))
        val full = fixture()
        val truncated = tmp.newFile("truncated.exe-74ec33596a84c560.2.bin")
        truncated.writeBytes(full.readBytes().copyOf(full.length().toInt() - 5))
        assertNull(FexCodeMaps.readInfo(truncated))
    }

    @Test
    fun `rejects a map without a main executable record`() {
        val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        buf.putLong(1L).putInt(0x1000).putLong(1L).putInt(0x2000)
        val file = tmp.newFile("blocks.exe-0000000000000001.3.bin").apply { writeBytes(buf.array()) }
        assertNull(FexCodeMaps.readInfo(file))
    }

    private fun mapWithPairs(vararg pairs: Pair<Int, Int>): ByteArray {
        val path = "C:\\game\\game.exe".toByteArray()
        val libraryBytes = (12 + 8 + path.size + 1 + 3) and 3.inv()
        val buf = ByteBuffer.allocate(20 + libraryBytes + 12 + pairs.size * 36).order(ByteOrder.LITTLE_ENDIAN)
        buf.putLong(-1L).putInt(-17).putLong(7L)
        val start = buf.position()
        buf.putLong(-1L).putInt(-1).putLong(7L).put(path).put(0)
        buf.position(start + libraryBytes)
        buf.putLong(7L).putInt(0x1000)
        for ((site, target) in pairs) buf.putLong(-1L).putInt(-35).putLong(7L).putInt(site).putLong(7L).putInt(target)
        return buf.array()
    }

    // Written by FEX 2611.1-gn9 on an AYN Odin 3 for the Castlevania Belmont's Curse demo with indirect branch
    // recording on, cut to its first 300 blocks and 700 indirect branch records (all 33 library records kept).
    private val indirectFixtureName = "castlevania_demo.exe-dc4dfc928a9853a9.134401664583785092.bin"

    private fun indirectFixture(): File {
        val bytes = javaClass.classLoader!!.getResourceAsStream("fexcodemaps/$indirectFixtureName")!!.use { it.readBytes() }
        return tmp.newFile(indirectFixtureName).apply { writeBytes(bytes) }
    }

    // Extension records as FEX writes them: {all ones, 0xffffffdc}, u8 kind, u8 version, u16 0, u32 payload
    // length, payload; zero-padded to a multiple of 12 bytes, and the length includes the padding.
    private fun extension(kind: Int, version: Int, payload: ByteArray): ByteArray {
        val padded = (20 + payload.size + 11) / 12 * 12 - 20
        val buf = ByteBuffer.allocate(20 + padded).order(ByteOrder.LITTLE_ENDIAN)
        buf.putLong(-1L).putInt(-36).put(kind.toByte()).put(version.toByte()).putShort(0).putInt(padded).put(payload)
        return buf.array()
    }

    private fun entryFlags(offset: Int, flags: Int) =
        extension(2, 1, ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putLong(7L).putInt(offset).putInt(flags).array())

    private fun codeWrite(page: Int, reasons: Int) =
        extension(3, 1, ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putLong(7L).putInt(page).put(reasons.toByte()).array())

    private val bothKinds = FexCodeMaps.KNOWN_EXTENSIONS

    /** The pair-free map of [mapWithPairs], then [records], then one more block at 0x5000. */
    private fun mapWith(vararg records: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(mapWithPairs())
        records.forEach { out.write(it) }
        out.write(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putLong(7L).putInt(0x5000).array())
        return out.toByteArray()
    }

    private fun extensionsIn(map: File): List<FexCodeMaps.Extension> {
        val found = ArrayList<FexCodeMaps.Extension>()
        FexCodeMaps.forEachRecord(map.readBytes()) { fileId, blockOffset, raw ->
            if (fileId == -1L && blockOffset == -36) found.add(FexCodeMaps.parseExtension(raw)!!)
        }
        return found
    }

    @Test
    fun `the FEX mask is exactly the listed kinds`() {
        assertTrue(FexCodeMaps.isOpaque(FexCodeMaps.parseExtension(extension(9, 1, ByteArray(4)))!!))
        assertTrue(FexCodeMaps.isOpaque(FexCodeMaps.parseExtension(extension(3, 2, ByteArray(16)))!!))
        assertFalse(FexCodeMaps.isOpaque(FexCodeMaps.parseExtension(codeWrite(0x1000, 1))!!))
        assertEquals(0, FexCodeMaps.extensionBit(32))
    }

    @Test
    fun `file hashes are cached by path, size and modification time`() {
        val cache = File(tmp.root, "hashes/cache.json")
        val lib = tmp.newFile("game.dll").apply { writeBytes("abc".toByteArray()) }
        val abc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

        val first = FexFileHashes(cache)
        assertEquals(abc, first.sha256(lib))
        assertEquals(abc, first.sha256(lib))
        assertEquals(1, first.hashed)
        first.save()
        assertTrue(cache.isFile)

        // A later pass reads the cache and does not read the file again.
        val second = FexFileHashes(cache)
        assertEquals(abc, second.sha256(lib))
        assertEquals(0, second.hashed)

        // Changed content with a new size and time is hashed again.
        lib.writeBytes("abcd".toByteArray())
        lib.setLastModified(lib.lastModified() + 5_000)
        assertEquals("88d4266fd4e6338d13b845fcf289579d209c897823b9217da3e161936f031589", second.sha256(lib))
        assertEquals(1, second.hashed)
        assertNull(second.sha256(File(tmp.root, "missing.dll")))
    }

    @Test
    fun `a known kind with another payload length is skipped as unknown`() {
        val map = tmp.newFile("game.exe-0000000000000007.18.bin").apply {
            writeBytes(mapWith(extension(2, 1, ByteArray(4)), extension(3, 1, ByteArray(20))))
        }
        val info = FexCodeMaps.readInfo(map)!!
        assertEquals(2, info.entries)
        assertEquals(0, info.entryFlags)
        assertEquals(0, info.codeWrites)
        assertEquals(2, info.otherExtensions)
    }

    @Test
    fun `the payload length is skipped exactly, with no padding of the reader's own`() {
        // A 6-byte payload with length 6: the next block starts right after it.
        val record = ByteBuffer.allocate(26).order(ByteOrder.LITTLE_ENDIAN).putLong(-1L).putInt(-36).put(9.toByte()).put(1.toByte()).putShort(0).putInt(6).array()
        val map = tmp.newFile("game.exe-0000000000000007.19.bin").apply { writeBytes(mapWith(record)) }
        val info = FexCodeMaps.readInfo(map)!!
        assertEquals(2, info.entries)
        assertEquals(1, info.otherExtensions)
    }

    // Shared test vectors: the FEX writer test (GameNative/FEX, unittests/APITests/CodeMap.cpp) writes these
    // bytes, and the code map server tests read them. File id 0x1122334455667788.
    private val kind2Hex = "ffffffffffffffffdcffffff02010000100000008877665544332211bc1a000001000000"
    private val kind3Hex = "ffffffffffffffffdcffffff030100001000000088776655443322110030000008000000"
    private val kind9Hex = "ffffffffffffffffdcffffff090100001c0000000102030405060708090a0b0c0d0e0f10111213140000000000000000"
    private val mapHeadHex = "ffffffffffffffffefffffff8877665544332211" +
        "ffffffffffffffffffffffff8877665544332211433a5c67616d655c67616d652e65786500000000" +
        "8877665544332211001000008877665544332211bc1a0000"
    private val mapHex = mapHeadHex + kind2Hex + kind3Hex + kind9Hex

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    // Kind 1 (blocks that ran) shared test vector: file id 0x1122334455667788, blocks 0x1000, 0x1005,
    // 0x1040, 0x1ffe and 0x3010; payload 25 bytes and 3 bytes of padding.
    private val kind1Hex = "ffffffffffffffffdcffffff010100001c000000887766554433221102000000010309002040c75f6f01000303000000"

    // A second record for the same file: 0x1005 (already in kind1Hex), 0x1100 and 0x2000.
    private val kind1LaterHex = "ffffffffffffffffdcffffff010100001c0000008877665544332211020000000101068ad30100000000000000000000"

    // Both records OR-ed: 0x1000, 0x1005, 0x1040, 0x1100, 0x1ffe, 0x2000, 0x3010.
    private val kind1MergedHex = "ffffffffffffffffdcffffff0101000028000000887766554433221103000000010409002040875f7ffd000000000000000303000000000000000000"

    // Only the blocks of kind1LaterHex that kind1Hex does not have: 0x1100 and 0x2000.
    private val kind1NewHex = "ffffffffffffffffdcffffff010100001c00000088776655443322110200000001000703000000000000000000000000"

    private val vectorFileId = 0x1122334455667788L

    // More shared vectors for the same file id: 0x0000, 0x1005 and 0x1100 (page 0 with K 0, page 1 with K 6),
    // then three records that do not decode: K 13, a page count of 3 (the third entry runs past the payload)
    // and version 2.
    private val kind1SharedSecondHex = "ffffffffffffffffdcffffff010100001c000000887766554433221102000000000000000001068ad301000000000000"
    private val kind1K13Hex = "ffffffffffffffffdcffffff010100001c00000088776655443322110200000001030d002040c75f6f01000303000000"
    private val kind1Pages3Hex = "ffffffffffffffffdcffffff010100001c000000887766554433221103000000010309002040c75f6f01000303000000"
    private val kind1V2Hex = "ffffffffffffffffdcffffff010200001c000000887766554433221102000000010309002040c75f6f01000303000000"

    private fun executedIn(map: File): List<Int> =
        FexCodeMaps.executedBlocksOf(map.readBytes()).offsetsOf(vectorFileId)

    private fun blockSet(vararg offsets: Int) = FexExecutedBlocks.BlockSet().apply {
        for (offset in offsets) add(vectorFileId, offset ushr 12, shortArrayOf((offset and 0xfff).toShort()))
    }

    @Test
    fun `decodes the executed block test vector`() {
        val bytes = hex(kind1Hex)
        assertEquals(48, bytes.size)
        val record = FexExecutedBlocks.decode(bytes, 20, 0x1c)!!
        assertEquals(vectorFileId, record.fileId)
        assertEquals(listOf(1, 3), record.pages.map { it.page })
        assertEquals(5, record.blocks)

        val map = tmp.newFile("game.exe-1122334455667788.30.bin").apply { writeBytes(hex(mapHeadHex + kind1Hex)) }
        val info = FexCodeMaps.readInfo(map)!!
        assertEquals(2, info.entries)
        assertEquals(1, info.executedBlockRecords)
        assertEquals(5, info.executedBlocks)
        assertEquals(0, info.otherExtensions)
        assertEquals(1, info.extensions)
        assertEquals(listOf(0x1000, 0x1005, 0x1040, 0x1ffe, 0x3010), executedIn(map))
        assertEquals(1, extensionsIn(map).single().kind)
    }

    @Test
    fun `the encoder writes the test vectors byte for byte`() {
        assertEquals(kind1Hex, hexOf(blockSet(0x1000, 0x1005, 0x1040, 0x1ffe, 0x3010).encode()))
        assertEquals(kind1LaterHex, hexOf(blockSet(0x1005, 0x1100, 0x2000).encode()))
        // The Rice parameter with the fewest bits, the smallest one on a tie (9 and 10 both take 47 bits).
        assertEquals(9, FexExecutedBlocks.bestK(shortArrayOf(0x000, 0x005, 0x040, 0xffe)))
        assertEquals(3, FexExecutedBlocks.bestK(shortArrayOf(0x010)))
    }

    @Test
    fun `reads the other shared vectors`() {
        val map = tmp.newFile("game.exe-1122334455667788.38.bin").apply {
            writeBytes(hex(mapHeadHex + kind1Hex + kind1SharedSecondHex + kind1K13Hex + kind1Pages3Hex + kind1V2Hex))
        }
        val info = FexCodeMaps.readInfo(map)!!
        assertEquals(2, info.executedBlockRecords)
        assertEquals(8, info.executedBlocks)
        assertEquals(3, info.otherExtensions)
        assertEquals(listOf(0x0000, 0x1000, 0x1005, 0x1040, 0x1100, 0x1ffe, 0x3010), executedIn(map))
        // Same Rice parameter rule, so the same bytes.
        assertEquals(kind1SharedSecondHex, hexOf(blockSet(0x0000, 0x1005, 0x1100).encode()))
    }

    @Test
    fun `payload limits`() {
        // File id 0, one page, the entry bytes, then 4 zero bytes.
        fun decodes(vararg entry: Int): Boolean {
            val payload = ByteBuffer.allocate(12 + entry.size + 4).order(ByteOrder.LITTLE_ENDIAN).putLong(0L).putInt(1)
                .put(ByteArray(entry.size) { entry[it].toByte() }).array()
            return FexExecutedBlocks.decode(payload, 0, payload.size) != null
        }
        assertTrue(decodes(0, 0, 0)) // offset 0
        assertFalse(decodes(0, 0x80, 0x20, 0)) // 4097 blocks
        assertTrue(decodes(0, 0xff, 0x1f, 0, *IntArray(512))) // 4096 blocks
        assertFalse(decodes(0, 0, 12, 0x01, 0x00)) // offset 4096
        assertTrue(decodes(0, 0, 12, 0xfe, 0x1f)) // offset 4095
        assertFalse(decodes(0x80, 0x80, 0x40, 0, 0)) // page 0x100000
        assertTrue(decodes(0xff, 0xff, 0x3f, 0, 0)) // page 0xfffff
        assertFalse(decodes(0x80, 0x80, 0x80, 0x80, 0x80, 0x00, 0, 0)) // a 6-byte LEB128
        assertFalse(decodes(0x80, 0x80, 0x80, 0x80, 0x10, 0, 0)) // a LEB128 over 32 bits
    }

    private fun hexOf(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    @Test
    fun `encoded records decode to the same blocks`() {
        val random = java.util.Random(7)
        for (round in 0 until 20) {
            val truth = java.util.TreeSet<Int>()
            val span = if (round % 2 == 0) 1 shl 16 else 1 shl 26
            repeat(random.nextInt(30_000) + 1) { truth.add(random.nextInt(span)) }
            truth.add(0)
            if (round == 0) for (offset in 0x7000 until 0x8000) truth.add(offset) // one page with every offset
            val set = FexExecutedBlocks.BlockSet()
            for ((page, offsets) in truth.groupBy { it ushr 12 }) {
                set.add(vectorFileId, page, offsets.map { (it and 0xfff).toShort() }.toShortArray())
            }
            assertEquals(truth.size, set.size)
            val bytes = set.encode()
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            var pos = 0
            while (pos < bytes.size) {
                assertEquals(-36, buf.getInt(pos + 8))
                assertEquals(1, bytes[pos + 12].toInt())
                val payloadBytes = buf.getInt(pos + 16)
                assertEquals(0, (20 + payloadBytes) % 12)
                assertTrue(payloadBytes <= FexExecutedBlocks.MAX_PAYLOAD_BYTES + 11)
                pos += 20 + payloadBytes
            }
            assertEquals(bytes.size, pos)
            assertEquals(truth.toList(), FexCodeMaps.executedBlocksOf(bytes).offsetsOf(vectorFileId))
        }
    }

    @Test
    fun `executed block records do not count toward the map size limit`() {
        val head = hex(mapHeadHex)
        val records = hex(kind1Hex)
        val blocks = ((FexCodeMaps.MAX_MAP_BYTES - head.size) / 12).toInt() // the largest map that is read today
        fun write(name: String, blockCount: Int, executedRecords: Int) = tmp.newFile(name).apply {
            outputStream().buffered().use { out ->
                out.write(head)
                val block = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putLong(vectorFileId).putInt(0x1000).array()
                repeat(blockCount) { out.write(block) }
                repeat(executedRecords) { out.write(records) }
            }
        }
        val near = write("near.exe-1122334455667788.36.bin", blocks, 1000)
        assertTrue(near.length() > FexCodeMaps.MAX_MAP_BYTES)
        val info = FexCodeMaps.readInfo(near)!!
        assertEquals(1000, info.executedBlockRecords)
        assertEquals(blocks + 2, info.entries)

        // Over the limit without its kind 1 records: unreadable, as before.
        assertNull(FexCodeMaps.readInfo(write("over.exe-1122334455667788.37.bin", blocks + 1, 1)))
    }

    private fun mapStartedAt(ms: Long) = tmp.newFile("game.exe-0000000000000007.${ms * 10_000 + 116444736000000000L}.bin")

    // Main executable, one library load, one kind 8 record (token 0x06000001, count 3).
    private val managedMapHex =
        "ffffffffffffffffefffffff" + "efcdab8967452301" +
            "ffffffffffffffffffffffff" + "8877665544332211" + "433a5c475c412e646c6c0000" +
            "ffffffffffffffffdcffffff" + "0801000010000000" + "8877665544332211" + "01000006" + "03000000"

    private fun managedCount(count: Int) = FexCodeMaps.extensionRecord(8, 0x1122334455667788L, 0x06000001, count)

}
