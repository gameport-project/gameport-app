package app.gameport.core.patch.signing

import app.gameport.core.patch.SigningKeyStore
import app.gameport.core.patch.patchLog
import com.android.apksig.ApkSigner
import java.io.File

/** One way of signing an APK where it is. When it throws, the file may be half written and is not used again. */
internal class InPlaceSigner(val name: String, val sign: (File) -> Unit)

/**
 * Produces the signed APK of a patched game. The game is written once and signed where it is, by the first of [inPlace] that succeeds.
 * If none does, it is written aside and apksig signs a copy of it, so a game is never left unsigned.
 */
internal class ApkSigning(
    private val keys: SigningKeyStore,
    private val inPlace: List<InPlaceSigner>,
) {
    /**
     * [write] puts the unsigned APK in the file it is given, and may be called again when a way of signing fails.
     * [onWritten] is called once, between the first write and the first attempt to sign.
     */
    fun writeSigned(output: File, unsigned: File, write: (File) -> Unit, onWritten: () -> Unit) {
        write(if (inPlace.isEmpty()) unsigned else output)
        onWritten()
        for ((index, signer) in inPlace.withIndex()) {
            if (index > 0) write(output)
            val failure = runCatching { signer.sign(output) }.exceptionOrNull()
            if (failure == null) {
                patchLog(android.util.Log.INFO, "signed with ${signer.name}")
                return
            }
            patchLog(android.util.Log.WARN, "signing with ${signer.name} failed, trying the next way: $failure")
            // Deleted before anything else is written: a full disk would otherwise have to hold one more copy of the game.
            output.delete()
        }
        if (inPlace.isNotEmpty()) write(unsigned)
        signCopy(unsigned, output)
        patchLog(android.util.Log.INFO, "signed with a copy")
    }

    private fun signCopy(unsigned: File, output: File) {
        ApkSigner.Builder(listOf(keys.signerConfig()))
            .setInputApk(unsigned)
            .setOutputApk(output)
            .setMinSdkVersion(MIN_SDK)
            // v2/v3 are enough from Android 7; the entries were aligned when the APK was rebuilt and
            // must stay where they are, or native libraries stop being mappable.
            .setV1SigningEnabled(false)
            .setAlignmentPreserved(true)
            .setLibraryPageAlignmentBytes(LIBRARY_PAGE_ALIGNMENT)
            .build()
            .sign()
    }

    companion object {
        private const val MIN_SDK = 29
        private const val LIBRARY_PAGE_ALIGNMENT = 16 * 1024

        /** The ways of signing in place, fastest first. [nativeDigester] is null where the Rust library cannot be used. */
        fun create(keys: SigningKeyStore, nativeDigester: ContentDigester?): ApkSigning = ApkSigning(
            keys,
            listOfNotNull(
                nativeDigester?.let { digester -> InPlaceSigner("Rust") { RustApkSigner.sign(it, keys, digester) } },
                InPlaceSigner("Kotlin") { KotlinApkSigner.sign(it, keys, MIN_SDK) },
            ),
        )
    }
}
