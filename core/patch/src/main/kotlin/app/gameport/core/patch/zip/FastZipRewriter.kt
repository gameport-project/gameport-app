package app.gameport.core.patch.zip

import app.gameport.core.patch.PatchSession

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile

/**
 * The same rebuild as [ZipRewriter], with the bytes of the untouched entries copied from file to file by the system
 * ([FileChannel.transferTo]) and never brought into the app's memory. It writes plain zip only, which is all an APK can be:
 * anything else throws, and the caller takes [ZipRewriter].
 */
internal object FastZipRewriter {
    private const val LOCAL_SIGNATURE = 0x04034b50
    private const val DIRECTORY_SIGNATURE = 0x02014b50
    private const val END_SIGNATURE = 0x06054b50
    private const val UTF8_FLAG = 0x0800
    private const val MAX_32 = 0xFFFF_FFFEL
    private const val MAX_16 = 0xFFFE

    private class Written(val name: ByteArray, val flags: Int, val method: Int, val time: Int, val crc: Long, val compressed: Long, val size: Long, val offset: Long, val madeBy: Int, val external: Long)

    fun rewrite(
        input: File,
        output: File,
        replaced: Map<String, ByteArray>,
        stored: Map<String, ByteArray>,
        dropIf: (String) -> Boolean,
        streamed: Map<String, PatchSession.StreamedFile> = emptyMap(),
    ) {
        ZipFile.builder().setFile(input).get().use { source ->
            RandomAccessFile(input, "r").use { from ->
                RandomAccessFile(output, "rw").use { to ->
                    to.setLength(0)
                    val out = to.channel
                    val records = ArrayList<Written>()
                    val names = HashSet<String>()

                    fun header(name: String, nameBytes: ByteArray, flags: Int, method: Int, time: Int, crc: Long, compressed: Long, size: Long, madeBy: Int, external: Long) {
                        check(names.add(name)) { "two entries named $name" }
                        check(compressed in 0..MAX_32 && size in 0..MAX_32 && crc >= 0) { "sizes of $name need zip64 or are unknown" }
                        val offset = out.position()
                        check(offset <= MAX_32) { "the archive needs zip64" }
                        val extra = if (method == ZipEntry.STORED) alignment(offset, name, nameBytes.size) else ByteArray(0)
                        val buffer = ByteBuffer.allocate(30 + nameBytes.size + extra.size).order(ByteOrder.LITTLE_ENDIAN)
                        buffer.putInt(LOCAL_SIGNATURE).putShort(20).putShort(flags.toShort()).putShort(method.toShort()).putInt(time)
                            .putInt(crc.toInt()).putInt(compressed.toInt()).putInt(size.toInt())
                            .putShort(nameBytes.size.toShort()).putShort(extra.size.toShort()).put(nameBytes).put(extra)
                        out.writeFully(buffer.apply { flip() })
                        records += Written(nameBytes, flags, method, time, crc, compressed, size, offset, madeBy, external)
                    }

                    val entries = source.entries
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val name = entry.name
                        if (dropIf(name) || name in replaced || name in stored || name in streamed || entry.isDirectory) continue
                        // A name that is not simply its bytes read as UTF-8 (another encoding, a unicode path field, a Windows backslash) is one that
                        // commons-compress rewrites: copying the bytes would give the entry another name, or a second one of the same name.
                        check(entry.rawName.contentEquals(name.toByteArray(Charsets.UTF_8))) { "the name of $name is not stored as it reads" }
                        check(entry.method == ZipEntry.STORED || entry.method == ZipEntry.DEFLATED) { "method ${entry.method}" }
                        check(!entry.generalPurposeBit.usesEncryption()) { "encrypted entry" }
                        val flags = if (entry.generalPurposeBit.usesUTF8ForNames()) UTF8_FLAG else 0
                        header(name, entry.rawName, flags, entry.method, dosTime(entry.time), entry.crc, entry.compressedSize, entry.size, (entry.platform shl 8) or 20, entry.externalAttributes)
                        from.channel.copyFully(entry.dataOffset, entry.compressedSize, out)
                    }
                    val now = dosTime(System.currentTimeMillis())
                    fun added(name: String, method: Int, crc: Long, compressed: Long, size: Long) =
                        header(name, name.toByteArray(Charsets.UTF_8), UTF8_FLAG, method, now, crc, compressed, size, 20, 0)
                    replaced.forEach { (name, bytes) ->
                        val packed = deflate(bytes)
                        added(name, ZipEntry.DEFLATED, crcOf(bytes), packed.size.toLong(), bytes.size.toLong())
                        out.writeInPieces(packed)
                    }
                    stored.forEach { (name, bytes) ->
                        added(name, ZipEntry.STORED, crcOf(bytes), bytes.size.toLong(), bytes.size.toLong())
                        out.writeInPieces(bytes)
                    }
                    streamed.forEach { (name, file) ->
                        check(file.file.length() == file.size && crcOf(file.file) == file.crc) { "$name is not the size or the content announced" }
                        added(name, ZipEntry.STORED, file.crc, file.size, file.size)
                        RandomAccessFile(file.file, "r").use { it.channel.copyFully(0, file.size, out) }
                    }

                    check(records.size <= MAX_16) { "too many entries without zip64" }
                    val start = out.position()
                    val directory = ByteBuffer.allocate(records.sumOf { 46 + it.name.size } + 22).order(ByteOrder.LITTLE_ENDIAN)
                    for (r in records) {
                        directory.putInt(DIRECTORY_SIGNATURE).putShort(r.madeBy.toShort()).putShort(20).putShort(r.flags.toShort()).putShort(r.method.toShort()).putInt(r.time)
                            .putInt(r.crc.toInt()).putInt(r.compressed.toInt()).putInt(r.size.toInt()).putShort(r.name.size.toShort())
                            .putShort(0).putShort(0).putShort(0).putShort(0).putInt(r.external.toInt()).putInt(r.offset.toInt()).put(r.name)
                    }
                    val length = directory.position()
                    check(start + length <= MAX_32) { "the archive needs zip64" }
                    directory.putInt(END_SIGNATURE).putShort(0).putShort(0).putShort(records.size.toShort()).putShort(records.size.toShort())
                        .putInt(length).putInt(start.toInt()).putShort(0)
                    out.writeFully(directory.apply { flip() })
                }
            }
        }
    }

    private fun FileChannel.writeFully(buffer: ByteBuffer) {
        while (buffer.hasRemaining()) write(buffer)
    }

    private fun FileChannel.writeInPieces(bytes: ByteArray) {
        var offset = 0
        while (offset < bytes.size) {
            val length = minOf(1 shl 20, bytes.size - offset)
            writeFully(ByteBuffer.wrap(bytes, offset, length))
            offset += length
        }
    }

    private fun FileChannel.copyFully(position: Long, count: Long, to: FileChannel) {
        var done = 0L
        while (done < count) {
            val moved = transferTo(position + done, count - done, to)
            check(moved > 0) { "the source ended before its entry did" }
            done += moved
        }
    }

    private fun crcOf(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value

    private fun crcOf(file: File): Long {
        val crc = CRC32()
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                crc.update(buffer, 0, read)
            }
        }
        return crc.value
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        return try {
            deflater.setInput(bytes)
            deflater.finish()
            val out = ByteArrayOutputStream(bytes.size / 2 + 64)
            val buffer = ByteArray(64 * 1024)
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun dosTime(millis: Long): Int {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = millis }
        val year = c.get(java.util.Calendar.YEAR)
        if (year < 1980 || year > 2107) return 0x210000
        return ((year - 1980) shl 25) or ((c.get(java.util.Calendar.MONTH) + 1) shl 21) or (c.get(java.util.Calendar.DAY_OF_MONTH) shl 16) or
            (c.get(java.util.Calendar.HOUR_OF_DAY) shl 11) or (c.get(java.util.Calendar.MINUTE) shl 5) or (c.get(java.util.Calendar.SECOND) shr 1)
    }

    /** Same padding as [ZipRewriter]: a zipalign-style extra field that puts the data on its boundary. */
    private fun alignment(offset: Long, name: String, nameLength: Int): ByteArray {
        val boundary = if (name.endsWith(".so")) 16 * 1024 else 4
        var padding = ((boundary - (offset + 30 + nameLength) % boundary) % boundary).toInt()
        if (padding == 0) return ByteArray(0)
        if (padding < 4) padding += boundary
        return ByteArray(padding).also {
            it[0] = 0x35
            it[1] = 0xD9.toByte()
            it[2] = ((padding - 4) and 0xFF).toByte()
            it[3] = ((padding - 4) shr 8).toByte()
        }
    }
}
