package app.gameport.core.install

import android.content.pm.PackageManager
import android.os.Parcel
import android.util.Base64
import java.io.File

/**
 * Reads the signing certificates of a downloaded APK, before GamePort re-signs it, and keeps them in two forms:
 * - a list of Base64 strings (DER bytes), one per signer, for the deprecated `signatures` field of PackageInfo;
 * - a Base64 of the serialized `SigningInfo` (through its own Parcelable writer), for the modern `signingInfo` field.
 *
 * The hook gives these back to the game when it asks for its own signatures (see `app.gameport.hook.PackageManagerFacade`). The Parcel form avoids the hidden-API fields of
 * `SigningInfo.mSigningDetails`, which are blocked since Android 13. An empty [Captured.certs] means nothing could be read; the install carries on without, as it did before.
 */
object OriginalApkSignatures {
    data class Captured(val certs: List<String>, val signingInfoBytes: String?) {
        fun isEmpty(): Boolean = certs.isEmpty() && signingInfoBytes == null
    }

    val EMPTY = Captured(emptyList(), null)

    fun read(apk: File, packageManager: PackageManager): Captured = runCatching {
        val info = packageManager.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES) ?: return EMPTY
        val signingInfo = info.signingInfo
        val signers = signingInfo?.apkContentsSigners ?: @Suppress("DEPRECATION") info.signatures
        val certs = signers.orEmpty().map { Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP) }
        val signingInfoBytes = signingInfo?.let { marshal(it) }
        Captured(certs, signingInfoBytes)
    }.getOrDefault(EMPTY)

    /** Serialises the SigningInfo through its own Parcelable writer: the game reads it back with SigningInfo.CREATOR, no hidden field touched. */
    private fun marshal(signingInfo: android.content.pm.SigningInfo): String? = runCatching {
        val parcel = Parcel.obtain()
        try {
            signingInfo.writeToParcel(parcel, 0)
            Base64.encodeToString(parcel.marshall(), Base64.NO_WRAP)
        } finally {
            parcel.recycle()
        }
    }.getOrNull()

    /**
     * Where the certificates are kept between the patch and the final install, so a resumed try finds them without the original APK being on disk any more. The file lives
     * in the install work directory itself (not in `patched/`), so a try that wipes `patched/` to patch again from scratch (see [GameInstallRepository]) does not take it
     * with it. The name starts with a dot so [app.gameport.core.model.ObbNames.placement] does not pick it up as an expansion file to place next to the game: file walks
     * that read the work directory ignore dot-prefixed files too. The whole work directory is removed when the install finishes.
     */
    private fun sidecar(workDirectory: File) = File(workDirectory, ".signing.b64")

    /** Writes the capture next to the patched APKs; the folder is removed with the install, so nothing lingers past it. */
    fun writeSidecar(workDirectory: File, captured: Captured) = runCatching {
        sidecar(workDirectory).parentFile?.mkdirs()
        val text = buildString {
            captured.certs.forEach { appendLine(it) }
            appendLine("--")
            append(captured.signingInfoBytes.orEmpty())
        }
        sidecar(workDirectory).writeText(text)
    }

    /** Reads what was written: an empty capture when the file is not there or cannot be read. */
    fun readSidecar(workDirectory: File): Captured = runCatching {
        val file = sidecar(workDirectory)
        if (!file.exists()) return EMPTY
        val lines = file.readText().split('\n')
        val divider = lines.indexOf("--").takeIf { it >= 0 } ?: return EMPTY
        val certs = lines.subList(0, divider).filter { it.isNotEmpty() }
        val bytes = lines.subList(divider + 1, lines.size).joinToString("\n").trim().ifEmpty { null }
        Captured(certs, bytes)
    }.getOrDefault(EMPTY)
}
