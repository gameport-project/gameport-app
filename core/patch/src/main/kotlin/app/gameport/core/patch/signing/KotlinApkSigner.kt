package app.gameport.core.patch.signing

import app.gameport.core.patch.SigningKeyStore

import com.android.apksig.DefaultApkSignerEngine
import com.android.apksig.util.DataSources
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Signs an APK where it is, instead of writing a signed copy of it.
 *
 * The rewrite of a patched game already leaves a complete, aligned APK on the disk. Signing it
 * with [com.android.apksig.ApkSigner] copied the whole file a second time, a gigabyte or more that
 * had to be read and written again for nothing. The signature only needs the digest of the
 * file, read once, and a small block placed between the last entry and the central directory,
 * so that is all this does: the entries are never moved, and the central directory, a few
 * hundred kilobytes, is the only part written again.
 *
 * The block itself, the digests and the padding come from apksig's own engine, the one
 * [com.android.apksig.ApkSigner] uses, so the result is the same signature.
 */
internal object KotlinApkSigner {
    /** Signs [apk] with the v2 and v3 schemes. Throws, leaving the file as it was or unreadable, when it cannot: the caller starts over the long way. */
    fun sign(apk: File, keys: SigningKeyStore, minSdk: Int) {
        RandomAccessFile(apk, "rw").use { file ->
            val sections = file.unsignedApkSections()
            val centralDirectoryOffset = sections.zipCentralDirectoryOffset
            val endOfDirectoryOffset = sections.zipEndOfCentralDirectoryOffset
            val engine = DefaultApkSignerEngine.Builder(listOf(keys.engineConfig()), minSdk)
                .setV1SigningEnabled(false)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(true)
                .build()
            engine.use {
                // The entries the signature covers, the directory, and the end record: three ranges of the same file.
                val entries = DataSources.asDataSource(file, 0, centralDirectoryOffset)
                val directory = DataSources.asDataSource(file, centralDirectoryOffset, endOfDirectoryOffset - centralDirectoryOffset)
                val end = DataSources.asDataSource(file, endOfDirectoryOffset, file.length() - endOfDirectoryOffset)
                val request = engine.outputZipSections2(entries, directory, end)
                    ?: error("the engine asked for no signing block")

                val block = request.apkSigningBlock
                val padding = request.paddingSizeBeforeApkSigningBlock
                val tail = ByteArray((file.length() - centralDirectoryOffset).toInt()).also {
                    file.seek(centralDirectoryOffset)
                    file.readFully(it)
                }
                // The end record holds the offset on 32 bits: a file too close to 4 GB would wrap it silently into a broken APK.
                val newDirectoryOffset = centralDirectoryOffset + padding + block.size
                check(newDirectoryOffset <= MAX_ZIP_OFFSET) { "the signed file would pass 4 GB" }
                val directoryLength = (endOfDirectoryOffset - centralDirectoryOffset).toInt()
                // The end record says where the directory starts: after the padding and the block now.
                ByteBuffer.wrap(tail, directoryLength + EOCD_DIRECTORY_OFFSET_FIELD, 4).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(newDirectoryOffset.toInt())

                file.seek(centralDirectoryOffset)
                file.write(ByteArray(padding))
                file.write(block)
                file.write(tail)
                file.setLength(file.filePointer)
                request.done()
                engine.outputDone()
            }
        }
    }
}
