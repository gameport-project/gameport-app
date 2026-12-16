package app.gameport.core.patch.signing

import java.io.File
import java.security.MessageDigest

/** Computes the SHA-256 content digest that the v2 and v3 APK signatures sign. */
internal fun interface ContentDigester {
    /** The signed content is the first [entries] bytes of [apk] followed by [padding] zeros, then [directory], then [end]. */
    fun digest(apk: File, entries: Long, padding: Int, directory: ByteArray, end: ByteArray): ByteArray
}

/** The digest computed by `libgameport_apkdigest.so` (sources in `core/patch/native/apkdigest`). */
internal object NativeContentDigest : ContentDigester {
    /**
     * This digester where it can be trusted, null where it cannot: no library for this processor, or a library whose answer on a known
     * file differs from the one computed here. Decided once for the life of the process.
     */
    fun orNull(scratch: File): ContentDigester? = synchronized(this) {
        usable ?: runCatching {
            System.loadLibrary("gameport_apkdigest")
            selfTest(scratch)
        }.getOrDefault(false).also { usable = it }
    }.let { if (it) this else null }

    private var usable: Boolean? = null

    override fun digest(apk: File, entries: Long, padding: Int, directory: ByteArray, end: ByteArray): ByteArray =
        compute(apk.path, entries, padding, directory, end)

    @JvmStatic
    private external fun compute(path: String, entries: Long, padding: Int, directory: ByteArray, end: ByteArray): ByteArray

    private fun selfTest(scratch: File): Boolean {
        val file = File.createTempFile("digest-check", null, scratch)
        return try {
            // Two pieces and a bit, so the cut in pieces and the padding that crosses one are both in the answer.
            val entries = ByteArray(2 * PIECE - 100) { (it % 251).toByte() }
            file.writeBytes(entries)
            val directory = ByteArray(300) { 3 }
            val end = ByteArray(22) { 4 }
            val expected = contentDigestOf(listOf(entries + ByteArray(4096), directory, end))
            digest(file, entries.size.toLong(), 4096, directory, end).contentEquals(expected)
        } finally {
            file.delete()
        }
    }

    private const val PIECE = 1 shl 20

    /** The same digest over sections held in memory: the reference of the self-test. */
    fun contentDigestOf(sections: List<ByteArray>): ByteArray {
        val sha = MessageDigest.getInstance("SHA-256")
        val pieces = mutableListOf<ByteArray>()
        for (section in sections) {
            for (start in section.indices step PIECE) {
                val length = minOf(PIECE, section.size - start)
                sha.update(0xa5.toByte())
                sha.update(littleEndian(length))
                sha.update(section, start, length)
                pieces += sha.digest()
            }
        }
        sha.update(0x5a.toByte())
        sha.update(littleEndian(pieces.size))
        pieces.forEach(sha::update)
        return sha.digest()
    }

    private fun littleEndian(value: Int) = ByteArray(4) { (value ushr (8 * it)).toByte() }
}
