package app.gameport.core.patch.signing

import app.gameport.core.patch.SigningKeyStore

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate

/**
 * Signs an APK where it is, like [KotlinApkSigner], with the digest of the file computed by a [ContentDigester].
 *
 * apksig computes that digest itself and leaves no way to hand it one, so the signing block (schemes v2 and v3, RSA with SHA-256) is
 * written here, following https://source.android.com/docs/security/features/apksigning/v2 and v3. Everything is computed before the
 * first byte is written: a failure up to that point leaves the file untouched.
 */
internal object RustApkSigner {
    private const val RSA_PKCS1_SHA256 = 0x0103
    private const val V2_BLOCK = 0x7109871a
    private const val V3_BLOCK = 0xf05368c0.toInt()
    private const val PADDING_BLOCK = 0x42726577
    private const val STRIPPING_PROTECTION = 0xbeeff00d.toInt()
    private const val V3_MIN_SDK = 28
    private const val PAGE = 4096
    private val MAGIC = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)

    fun sign(apk: File, keys: SigningKeyStore, digester: ContentDigester) {
        val (key, certificate) = keys.credentials()
        check(key.algorithm == "RSA") { "only an RSA key is signed with here" }
        RandomAccessFile(apk, "rw").use { file ->
            val sections = file.unsignedApkSections()
            val directoryOffset = sections.zipCentralDirectoryOffset
            val endOffset = sections.zipEndOfCentralDirectoryOffset
            val directory = ByteArray((endOffset - directoryOffset).toInt())
            val end = ByteArray((file.length() - endOffset).toInt())
            file.seek(directoryOffset)
            file.readFully(directory)
            file.readFully(end)

            // The block starts on a page. The zeros before it count as part of the entries, and the digest reads the end record
            // as pointing at the block.
            val padding = ((PAGE - directoryOffset % PAGE) % PAGE).toInt()
            val blockOffset = directoryOffset + padding
            val digest = digester.digest(apk, directoryOffset, padding, directory, end.withDirectoryAt(blockOffset))
            check(digest.size == 32) { "a SHA-256 digest has 32 bytes" }

            val block = signingBlock(digest, key, certificate)
            val newDirectoryOffset = blockOffset + block.size
            check(newDirectoryOffset <= MAX_ZIP_OFFSET) { "the signed file would pass 4 GB" }
            val newEnd = end.withDirectoryAt(newDirectoryOffset)

            file.seek(directoryOffset)
            file.write(ByteArray(padding))
            file.write(block)
            file.write(directory)
            file.write(newEnd)
            file.setLength(file.filePointer)
        }
    }

    private fun ByteArray.withDirectoryAt(offset: Long): ByteArray = copyOf().also {
        ByteBuffer.wrap(it, EOCD_DIRECTORY_OFFSET_FIELD, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(offset.toInt())
    }

    private fun signingBlock(digest: ByteArray, key: PrivateKey, certificate: X509Certificate): ByteArray {
        val digests = prefixed(prefixed(int(RSA_PKCS1_SHA256) + prefixed(digest)))
        val certificates = prefixed(prefixed(certificate.encoded))
        val publicKey = prefixed(certificate.publicKey.encoded)
        fun signatures(data: ByteArray): ByteArray {
            val signature = Signature.getInstance("SHA256withRSA").run {
                initSign(key)
                update(data)
                sign()
            }
            return prefixed(prefixed(int(RSA_PKCS1_SHA256) + prefixed(signature)))
        }

        // v2 says that a v3 signature exists too, so that removing v3 does not go unnoticed.
        val v2Data = digests + certificates + prefixed(prefixed(int(STRIPPING_PROTECTION) + int(3)))
        val v2 = prefixed(prefixed(prefixed(v2Data) + signatures(v2Data) + publicKey))
        val versions = int(V3_MIN_SDK) + int(Int.MAX_VALUE)
        val v3Data = digests + certificates + versions + prefixed(ByteArray(0))
        val v3 = prefixed(prefixed(prefixed(v3Data) + versions + signatures(v3Data) + publicKey))

        val pairs = ByteArrayOutputStream()
        fun pair(id: Int, value: ByteArray) {
            pairs.write(long(value.size + 4L))
            pairs.write(int(id))
            pairs.write(value)
        }
        pair(V2_BLOCK, v2)
        pair(V3_BLOCK, v3)
        // Filled up to whole pages: the two sizes and the magic around the pairs take 32 bytes.
        val missing = (PAGE - (pairs.size() + 32) % PAGE) % PAGE
        if (missing > 0) pair(PADDING_BLOCK, ByteArray((if (missing < 12) missing + PAGE else missing) - 12))

        val size = long(pairs.size() + 24L)
        return size + pairs.toByteArray() + size + MAGIC
    }

    private fun prefixed(bytes: ByteArray): ByteArray = int(bytes.size) + bytes
    private fun int(value: Int): ByteArray = ByteArray(4) { (value ushr (8 * it)).toByte() }
    private fun long(value: Long): ByteArray = ByteArray(8) { (value ushr (8 * it)).toByte() }
}
