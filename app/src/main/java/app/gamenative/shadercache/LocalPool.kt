package app.gamenative.shadercache

import java.io.File
import java.io.RandomAccessFile

/**
 * A container's own shader pool: one Fossilize archive holding every entry its recorded sessions captured, each once.
 * Sessions are added by appending the entries the pool does not have yet, so the pool only grows until it reaches its
 * size limit; after that new entries are left out.
 */
internal object LocalPool {

    /** What [append] did: how many entries it added and how many it left out for the size limit. */
    data class Result(val added: Int, val leftOut: Int)

    /**
     * Appends to [pool] the entries of [sources] it lacks, keeping the pool at most [maxBytes]. Creates the pool if
     * needed. An entry cut short at the end of the pool (an earlier append that was interrupted) is cut off first.
     */
    fun append(pool: File, sources: List<File>, maxBytes: Long): Result {
        val have = HashSet<String>()
        var end = FozArchive.HEADER_BYTES
        if (pool.isFile && pool.length() >= FozArchive.HEADER_BYTES) {
            FozArchive.forEachEntry(pool) { name, offset, length ->
                have.add(name)
                end = offset + length
            }
            // Not an archive at all: start it again.
            if (have.isEmpty() && !hasHeader(pool)) end = 0
        } else {
            end = 0
        }
        pool.parentFile?.mkdirs()
        var added = 0
        var leftOut = 0
        RandomAccessFile(pool, "rw").use { out ->
            if (end == 0L) {
                out.setLength(0)
                out.write(FozArchive.HEADER)
                end = FozArchive.HEADER_BYTES
            } else {
                out.setLength(end)
            }
            out.seek(end)
            for (source in sources) {
                if (!source.isFile) continue
                RandomAccessFile(source, "r").use { input ->
                    FozArchive.forEachEntry(source) { name, offset, length ->
                        if (name in have) return@forEachEntry
                        if (end + length > maxBytes) {
                            leftOut++
                            return@forEachEntry
                        }
                        val bytes = ByteArray(length.toInt())
                        input.seek(offset)
                        input.readFully(bytes)
                        out.write(bytes)
                        end += length
                        have.add(name)
                        added++
                    }
                }
            }
        }
        return Result(added, leftOut)
    }

    private fun hasHeader(file: File): Boolean = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val head = ByteArray(FozArchive.HEADER.size - 4)
            raf.readFully(head)
            head.contentEquals(FozArchive.HEADER.copyOf(head.size))
        }
    }.getOrDefault(false)
}
