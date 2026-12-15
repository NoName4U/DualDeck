package app.gamenative.utils

import android.content.Context
import app.gamenative.PrefManager
import com.winlator.container.Container
import com.winlator.contents.ContentsManager
import com.winlator.core.WineInfo
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * FEX code maps: the list of guest blocks FEX compiled for one process, written with
 * FEX_ENABLECODECACHINGWIP=1 to AppData/Local/fex-emu/codemap/new/ in the prefix. They are the
 * input to the offline code cache compiler and do not depend on the FEX build that wrote them,
 * so the app uploads them after a session when the container's FEXCore pack supports caching (it ships
 * the offline compiler) and the user has not turned the feature off.
 */
object FexCodeMaps {

    private const val TAG = "FexCodeMaps"
    private const val CODEMAP_DIR = ".wine/drive_c/users/xuser/AppData/Local/fex-emu/codemap/new"
    internal const val ENTRY_BYTES = 12
    internal const val MAX_MAP_BYTES = 32L * 1024 * 1024

    // Kind 1 records (about 1 byte per executed block) may add this much to a map on top of
    // MAX_MAP_BYTES, so they alone never make a map too large to read.
    internal const val MAX_EXECUTED_BLOCK_BYTES = 8L * 1024 * 1024
    internal const val MAX_FILE_BYTES = MAX_MAP_BYTES + MAX_EXECUTED_BLOCK_BYTES

    // Reserved file id that introduces a record instead of a block, and the record kinds.
    internal const val RESERVED_FILE_ID = -1L
    internal const val LOAD_EXTERNAL_LIBRARY = -1
    private const val SET_EXECUTABLE_32 = -18
    private const val SET_EXECUTABLE_64 = -17
    internal const val INDIRECT_BRANCH = -35
    internal const val PAIR_BYTES = 2 * ENTRY_BYTES

    // 0xffffffdc: extension record. After the entry: u8 kind, u8 version, u16 0, u32 payload length, then
    // the payload. FEX pads the record with zero bytes to a multiple of 12; the length includes that
    // padding. A reader skips exactly that many bytes, so it skips a kind, version or length it does not know.
    internal const val EXTENSION = -36
    internal const val EXTENSION_HEADER_BYTES = 8
    internal const val EXTENSION_EXECUTED_BLOCKS = FexExecutedBlocks.KIND
    internal const val EXTENSION_ENTRY_FLAGS = 2
    internal const val EXTENSION_CODE_WRITE = 3
    internal const val EXTENSION_VERSION = 1
    private const val EXTENSION_RUN_COUNTS = 4

    // Kind 8: managed method records, {assembly id u64, method token u32, count u32}.
    internal const val EXTENSION_MANAGED_METHODS = 8

    private const val EXTENSION_PAYLOAD_BYTES = 16

    // Kinds the app reads, deduplicates and merges, as FEX's CodeMapExtensions mask (bit kind - 1). Other
    // kinds, and these kinds at another version, go up unchanged when the server lists their kind.
    internal const val EXECUTED_BLOCKS_BIT = 1 shl (EXTENSION_EXECUTED_BLOCKS - 1)
    internal const val KNOWN_EXTENSIONS =
        EXECUTED_BLOCKS_BIT or (1 shl (EXTENSION_ENTRY_FLAGS - 1)) or (1 shl (EXTENSION_CODE_WRITE - 1))

    // FILETIME (100 ns since 1601) of the Unix epoch; map names end in the process start as a FILETIME.
    private const val FILETIME_UNIX_EPOCH = 116444736000000000L

    /**
     * A FEXCore pack that can write usable maps and load caches ships its offline compiler next to the
     * DLLs (GameNative series gn-6 and later). Checking for that file is the capability test; no
     * version string is parsed. Bundled upstream packs have no compiler and get nothing.
     */
    @JvmStatic
    fun packSupportsCodeCaches(installDir: File?): Boolean =
        installDir != null && File(installDir, "system32/FEXOfflineCompiler64.exe").isFile

    @JvmStatic
    fun supportsCodeMaps(context: Context, container: Container): Boolean =
        supportsCodeMaps(context, ContentsManager(context), container)

    /**
     * Same check with a caller's [ContentsManager], which has already scanned the installed packs.
     * An arm64ec Wine runs 64-bit code on FEX whatever the container's emulator setting says: that
     * setting only picks the emulator for 32-bit code.
     */
    @JvmStatic
    fun supportsCodeMaps(context: Context, contentsManager: ContentsManager, container: Container): Boolean {
        if (!WineInfo.fromIdentifier(context, contentsManager, container.wineVersion).isArm64EC) return false
        val profile = contentsManager.getProfileByEntryName("fexcore-${container.fexCoreVersion}") ?: return false
        return packSupportsCodeCaches(ContentsManager.getInstallDir(context, profile))
    }

    /** Whether this launch should have FEX write code maps: the user has code caches on and the pack supports them. */
    @JvmStatic
    fun captureEnabled(context: Context, container: Container): Boolean =
        PrefManager.fexCodeCacheUseEnabled && supportsCodeMaps(context, container)

    @JvmStatic
    fun captureEnabled(context: Context, contentsManager: ContentsManager, container: Container): Boolean =
        PrefManager.fexCodeCacheUseEnabled && supportsCodeMaps(context, contentsManager, container)

    fun codeMapDir(container: Container): File = File(container.rootDir, CODEMAP_DIR)

    /**
     * Whether FEX records indirect branch targets. Off: GameNative turned this on only once its code map
     * server accepted them, and DualDeck sends code maps nowhere.
     */
    @JvmStatic
    fun indirectBranchesEnabled(): Boolean = false

    /** The CodeMapExtensions mask for FEX (bit kind - 1). 0, for the same reason: FEX writes no extension records. */
    @JvmStatic
    fun extensionsEnabled(): Int = 0

    internal fun extensionBit(kind: Int): Int = if (kind in 1..31) 1 shl (kind - 1) else 0

    data class MapInfo(
        val mainExe: String,
        val mainFileId: String,
        val bitness: Int,
        val entries: Int,
        val libraries: Int,
        val indirectBranches: Int = 0,
        // Extension records of kind 2 (entry flags) and kind 3 (code writes) at a version the app reads.
        val entryFlags: Int = 0,
        val codeWrites: Int = 0,
        // Extension records of a kind or version the app does not read; they are uploaded unchanged only
        // when the server lists their kind, so in a delta they are the ones passed through.
        val otherExtensions: Int = 0,
        // Kind 1 records (blocks that ran) and the blocks in them, counted once per record.
        val executedBlockRecords: Int = 0,
        val executedBlocks: Int = 0,
        val managedMethods: Int = 0,
    ) {
        val extensions: Int get() = entryFlags + codeWrites + executedBlockRecords + otherExtensions + managedMethods
    }

    /**
     * Walks the map (FEXCore CodeMap): 12-byte entries {file id u64, block offset u32}, little
     * endian. The reserved file id (all ones) introduces a record instead of a block: offset
     * 0xffffffff = library load (u64 file id, NUL-terminated path padded to 4 bytes), offset
     * 0xffffffee / 0xffffffef = the main executable's file id for a 32-bit / 64-bit process,
     * offset 0xffffffdd = indirect branch: {file id, offset} of the jump or call, then of its target,
     * offset 0xffffffdc = extension record (see [EXTENSION]). An extension record cut off at the end of
     * the file ends the map: FEX writes the file in blocks, so the last record can be incomplete.
     * The [MAX_MAP_BYTES] limit applies to the map without its kind 1 records, which can add up to
     * [MAX_EXECUTED_BLOCK_BYTES]. The file name is "<exe>-<fileid>.<time>.bin" (CodeMap::GetBaseFilename).
     */
    fun readInfo(file: File): MapInfo? {
        if (file.length() < 2L * ENTRY_BYTES || file.length() > MAX_FILE_BYTES) return null
        val buf = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        var blocks = 0
        var libraries = 0
        var indirectBranches = 0
        var entryFlags = 0
        var codeWrites = 0
        var otherExtensions = 0
        var executedBlockRecords = 0
        var executedBlocks = 0
        var executedBlockBytes = 0L
        var managedMethods = 0
        var mainFileId: Long? = null
        var bitness = 0
        var cutOff = false
        while (buf.remaining() >= ENTRY_BYTES) {
            val fileId = buf.long
            val blockOffset = buf.int
            if (fileId != -1L) {
                blocks++
                continue
            }
            when (blockOffset) {
                -1 -> { // 0xffffffff: library load
                    if (buf.remaining() < 8) return null
                    buf.long
                    var end = buf.position()
                    while (end < buf.limit() && buf.get(end) != 0.toByte()) end++
                    if (end >= buf.limit()) return null
                    val next = (end + 1 + 3) and 3.inv()
                    if (next > buf.limit()) return null // padding cut off: not a complete record
                    buf.position(next)
                    libraries++
                }
                -18, -17 -> { // 0xffffffee / 0xffffffef: main executable
                    if (buf.remaining() < 8) return null
                    mainFileId = buf.long
                    bitness = if (blockOffset == -18) 32 else 64
                }
                INDIRECT_BRANCH -> {
                    if (buf.remaining() < PAIR_BYTES) return null
                    buf.position(buf.position() + PAIR_BYTES)
                    indirectBranches++
                }
                EXTENSION -> {
                    val start = buf.position() - ENTRY_BYTES
                    val ext = readExtension(buf)
                    if (ext == null) {
                        cutOff = true
                        break
                    }
                    if (ext.kind == EXTENSION_EXECUTED_BLOCKS) executedBlockBytes += buf.position() - start
                    when {
                        !ext.known -> otherExtensions++
                        ext.kind == EXTENSION_EXECUTED_BLOCKS -> {
                            executedBlockRecords++
                            executedBlocks += ext.executed!!.blocks
                        }
                        ext.kind == EXTENSION_ENTRY_FLAGS -> entryFlags++
                        ext.kind == EXTENSION_MANAGED_METHODS -> managedMethods++
                        else -> codeWrites++
                    }
                }
                else -> return null
            }
        }
        if ((buf.hasRemaining() && !cutOff) || mainFileId == null) return null
        if (file.length() - executedBlockBytes > MAX_MAP_BYTES || executedBlockBytes > MAX_EXECUTED_BLOCK_BYTES) return null
        if (blocks == 0 && indirectBranches == 0 && entryFlags == 0 && codeWrites == 0 && executedBlockRecords == 0 && otherExtensions == 0 && managedMethods == 0) return null
        return MapInfo(
            mapExe(file), "%016x".format(mainFileId), bitness, blocks, libraries, indirectBranches, entryFlags, codeWrites, otherExtensions,
            executedBlockRecords, executedBlocks, managedMethods,
        )
    }

    /** The executable a map was written for, from its name "<exe>-<fileid>.<time>.bin". */
    internal fun mapExe(map: File): String {
        val base = map.name.removeSuffix(".bin").substringBeforeLast('.')
        return base.substringBeforeLast('-').ifEmpty { base }
    }

    /**
     * Deletes the maps FEX wrote for this container once the session is over. [FexCodeCaches.afterSession] has
     * already kept its own copies for the on-device compile, so nothing else needs them.
     */
    fun discardAfterSession(container: Container) {
        val dir = codeMapDir(container)
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".bin") } ?: return
        files.forEach { it.delete() }
    }

    /** The blocks of every kind 1 record in [map], OR-ed. Records that do not decode are skipped. */
    internal fun executedBlocksOf(map: ByteArray): FexExecutedBlocks.BlockSet {
        val set = FexExecutedBlocks.BlockSet()
        forEachRecord(map) { fileId, blockOffset, raw ->
            if (fileId != RESERVED_FILE_ID || blockOffset != EXTENSION) return@forEachRecord
            parseExtension(raw)?.executed?.let { set.add(it) }
        }
        return set
    }

    /**
     * One extension record. [known] is set for a kind, version and length the app reads (kind 2 or 3
     * at [EXTENSION_VERSION] with a 16-byte payload); only then are [fileId], [offset] and [bits] read
     * from the payload. Kind 2 (entry flags): {file id u64, offset u32, flags u32}. Kind 3 (code write):
     * {file id u64, page offset u32, reasons u8, three 0 bytes}. Flags and reasons are bit sets; FEX
     * writes one bit per record, so the records of one entry or page can be OR-ed. Kind 1 (blocks
     * that ran, see [FexExecutedBlocks]) is known only when its payload decodes; [executed] then holds it.
     */
    internal class Extension(
        val kind: Int,
        val version: Int,
        val known: Boolean,
        val fileId: Long,
        val offset: Int,
        val bits: Int,
        val executed: FexExecutedBlocks.Record? = null,
    )

    /**
     * Reads the extension record that starts after the 12-byte entry at [buf]'s position and moves
     * past its payload (the length includes FEX's padding). Returns null when the record is cut off;
     * the position is then not defined. The reserved u16 is not checked.
     */
    internal fun readExtension(buf: ByteBuffer): Extension? {
        if (buf.remaining() < EXTENSION_HEADER_BYTES) return null
        val kind = buf.get().toInt() and 0xff
        val version = buf.get().toInt() and 0xff
        buf.short // reserved, 0
        val payloadBytes = buf.int.toLong() and 0xffffffffL
        if (payloadBytes > buf.remaining()) return null
        val payload = buf.position()
        buf.position(payload + payloadBytes.toInt())
        if (kind == EXTENSION_EXECUTED_BLOCKS) {
            val executed = if (version == FexExecutedBlocks.VERSION) {
                FexExecutedBlocks.decode(buf.array(), buf.arrayOffset() + payload, payloadBytes.toInt())
            } else {
                null
            }
            return if (executed == null) {
                Extension(kind, version, false, 0L, 0, 0)
            } else {
                Extension(kind, version, true, executed.fileId, 0, 0, executed)
            }
        }
        val known = (kind == EXTENSION_ENTRY_FLAGS || kind == EXTENSION_CODE_WRITE || kind == EXTENSION_MANAGED_METHODS) &&
            version == EXTENSION_VERSION && payloadBytes == EXTENSION_PAYLOAD_BYTES.toLong()
        if (!known) return Extension(kind, version, false, 0L, 0, 0)
        val fileId = buf.getLong(payload)
        val offset = buf.getInt(payload + 8)
        val bits = if (kind != EXTENSION_CODE_WRITE) buf.getInt(payload + 12) else buf.get(payload + 12).toInt() and 0xff
        return Extension(kind, version, true, fileId, offset, bits)
    }

    /**
     * Whether [ext] is a kind or version the app does not read, so it is uploaded unchanged when listed:
     * any kind but 1-3, or kind 1-3 at a version other than the one the app reads.
     */
    internal fun isOpaque(ext: Extension): Boolean = when (ext.kind) {
        EXTENSION_EXECUTED_BLOCKS -> ext.version != FexExecutedBlocks.VERSION
        EXTENSION_ENTRY_FLAGS, EXTENSION_CODE_WRITE, EXTENSION_MANAGED_METHODS -> ext.version != EXTENSION_VERSION
        else -> true
    }

    /** The extension record in [raw], a whole record as [forEachRecord] hands it over. */
    internal fun parseExtension(raw: ByteArray): Extension? =
        if (raw.size < ENTRY_BYTES) null else readExtension(ByteBuffer.wrap(raw, ENTRY_BYTES, raw.size - ENTRY_BYTES).order(ByteOrder.LITTLE_ENDIAN))

    /** A version [EXTENSION_VERSION] record of kind 2 or 3 with [bits] as its flags or reasons. */
    internal fun extensionRecord(kind: Int, fileId: Long, offset: Int, bits: Int): ByteArray {
        val buf = ByteBuffer.allocate(ENTRY_BYTES + EXTENSION_HEADER_BYTES + EXTENSION_PAYLOAD_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buf.putLong(RESERVED_FILE_ID).putInt(EXTENSION)
        buf.put(kind.toByte()).put(EXTENSION_VERSION.toByte()).putShort(0).putInt(EXTENSION_PAYLOAD_BYTES)
        buf.putLong(fileId).putInt(offset)
        if (kind != EXTENSION_CODE_WRITE) buf.putInt(bits) else buf.put(bits.toByte()).put(0.toByte()).putShort(0)
        return buf.array()
    }

    private class PendingExtension(val kind: Int, val fileId: Long, val offset: Int, var bits: Int)

    /** Walks a map and hands each entry or record to [visit] with its raw bytes. */
    internal fun forEachRecord(bytes: ByteArray, visit: (fileId: Long, blockOffset: Int, raw: ByteArray) -> Unit) {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        while (buf.remaining() >= ENTRY_BYTES) {
            val start = buf.position()
            val fileId = buf.long
            val blockOffset = buf.int
            if (fileId == RESERVED_FILE_ID) {
                when (blockOffset) {
                    LOAD_EXTERNAL_LIBRARY -> {
                        if (buf.remaining() < 8) return
                        buf.long
                        var end = buf.position()
                        while (end < buf.limit() && buf.get(end) != 0.toByte()) end++
                        if (end >= buf.limit()) return
                        val next = (end + 1 + 3) and 3.inv()
                        if (next > buf.limit()) return
                        buf.position(next)
                    }
                    SET_EXECUTABLE_32, SET_EXECUTABLE_64 -> {
                        if (buf.remaining() < 8) return
                        buf.long
                    }
                    INDIRECT_BRANCH -> {
                        if (buf.remaining() < PAIR_BYTES) return
                        buf.position(buf.position() + PAIR_BYTES)
                    }
                    EXTENSION -> readExtension(buf) ?: return
                    else -> return
                }
            }
            visit(fileId, blockOffset, bytes.copyOfRange(start, buf.position()))
        }
    }
}
