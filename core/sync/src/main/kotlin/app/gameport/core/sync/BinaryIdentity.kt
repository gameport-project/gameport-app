package app.gameport.core.sync

import java.io.InputStream
import java.security.MessageDigest

/**
 * What tells one build of a binary from another: its SHA-256, its size and, for a native library, the build id the linker wrote in it (which a symbol file is matched by). Two reports of
 * the same game can then be compared file by file: the same words mean the same build. Nothing here depends on the player.
 */
object BinaryIdentity {
    private const val HEAD_BYTES = 64 * 1024

    /** The result of reading one file: the hash, the size and the build id when there is one. */
    data class Fingerprint(val sha256: String, val size: Long, val buildId: String?) {
        fun text(): String = "sha256 $sha256, $size bytes" + (buildId?.let { ", BuildId $it" }.orEmpty())
    }

    /** Reads [input] once: the SHA-256 of the whole, and the build id from the start of it (an ELF's note is there). */
    fun of(input: InputStream): Fingerprint {
        val digest = MessageDigest.getInstance("SHA-256")
        val head = ByteArray(HEAD_BYTES)
        var headLength = 0
        var size = 0L
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
            if (headLength < HEAD_BYTES) {
                val take = minOf(read, HEAD_BYTES - headLength)
                System.arraycopy(buffer, 0, head, headLength, take)
                headLength += take
            }
            size += read
        }
        return Fingerprint(digest.digest().joinToString("") { "%02x".format(it) }, size, buildId(head.copyOf(headLength)))
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun le(b: ByteArray, at: Int, bytes: Int): Long {
        if (at < 0 || at + bytes > b.size) return -1
        var v = 0L
        for (i in bytes - 1 downTo 0) v = (v shl 8) or (b[at + i].toLong() and 0xff)
        return v
    }

    /** The GNU build id of a 64-bit little-endian ELF file, from its notes, or null when [head] is not one or holds none. */
    fun buildId(head: ByteArray): String? {
        if (head.size < 64 || head[0] != 0x7f.toByte() || head[1] != 'E'.code.toByte() || head[2] != 'L'.code.toByte() || head[3] != 'F'.code.toByte() || head[4].toInt() != 2) return null
        val phoff = le(head, 0x20, 8)
        val phentsize = le(head, 0x36, 2).toInt()
        val phnum = le(head, 0x38, 2).toInt()
        if (phoff < 0 || phentsize < 56 || phnum <= 0 || phnum > 64) return null
        for (i in 0 until phnum) {
            val ph = (phoff + i.toLong() * phentsize).toInt()
            if (le(head, ph, 4) != 4L) continue
            val offset = le(head, ph + 8, 8).toInt()
            val size = le(head, ph + 32, 8).toInt()
            if (offset < 0 || size <= 0 || offset + size > head.size) continue
            var at = offset
            while (at + 12 <= offset + size) {
                val nameSize = le(head, at, 4).toInt()
                val descSize = le(head, at + 4, 4).toInt()
                val type = le(head, at + 8, 4)
                if (nameSize < 0 || descSize < 0) return null
                val nameAt = at + 12
                val descAt = nameAt + ((nameSize + 3) and 3.inv())
                if (descAt + descSize > head.size) return null
                if (type == 3L && nameSize == 4 && String(head, nameAt, 3, Charsets.ISO_8859_1) == "GNU") {
                    return (0 until descSize).joinToString("") { "%02x".format(head[descAt + it]) }
                }
                at = descAt + ((descSize + 3) and 3.inv())
            }
        }
        return null
    }
}
