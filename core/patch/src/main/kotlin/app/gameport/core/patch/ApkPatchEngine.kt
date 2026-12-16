package app.gameport.core.patch

import app.gameport.core.patch.signing.ApkSigning
import app.gameport.core.patch.signing.ContentDigester
import app.gameport.core.patch.signing.NativeContentDigest
import app.gameport.core.patch.zip.ApkRewriter
import com.reandroid.apk.ApkModule
import com.reandroid.archive.ArchiveFile
import com.reandroid.archive.io.ZipFileInput
import java.io.File

/**
 * Applies [ApkPatch]es to an APK and signs the result. Only the manifest is decoded; every other
 * entry (game data, dex, native libraries) is copied through untouched, which keeps multi-gigabyte
 * games manageable.
 */
class ApkPatchEngine internal constructor(
    private val signingKeys: SigningKeyStore,
    /** The native digest where it can be used, asked for with a directory it may write its check in. */
    private val nativeDigester: (File) -> ContentDigester?,
) {
    constructor(signingKeys: SigningKeyStore) : this(signingKeys, NativeContentDigest::orNull)

    fun patch(
        input: File,
        output: File,
        patches: List<ApkPatch>,
        context: PatchContext,
        assets: PatchAssets,
        onStep: (String) -> Unit = {},
    ) {
        // How long each phase takes, written once the patch is done (tag GPPatchTime): what the time of a patch goes to.
        val clock = System.nanoTime()
        var phaseStart = clock
        val phases = mutableListOf<Pair<String, Long>>()
        fun phase(name: String) { val now = System.nanoTime(); phases += name to (now - phaseStart) / 1_000_000; phaseStart = now }
        val unsigned = File(output.parentFile, output.name + ".unsigned")
        // Where a patch keeps the temporary file of a game's data too large to hold in memory; emptied below, whatever happens.
        val work = File(output.parentFile, output.name + ".work")
        try {
            val archive = ArchiveFile(ZipFileInput(input))
            val apk = ApkModule("base", archive.createZipEntryMap()).apply { setCloseable(archive) }
            phase("open")
            val session = PatchSession(apk, findHookDex(input), work)
            phase("find-hook-dex")
            val manifest: ByteArray?
            try {
                patches.forEach { patch ->
                    onStep(patch.id)
                    patch.apply(session, context, assets)
                    phase("patch:" + patch.id)
                }
                manifest = session.manifestBytes()
                phase("manifest")
            } finally {
                apk.close()
            }

            val replaced = manifest?.let { mapOf(MANIFEST to it) }.orEmpty()
            // The old signature is void once anything changed; the new one replaces it.
            val dropIf = { name: String -> (name.startsWith("META-INF/") && SIGNATURE_FILE.matches(name)) || name in session.removals }
            val signing = ApkSigning.create(signingKeys, nativeDigester(output.absoluteFile.parentFile!!))
            onStep("write")
            signing.writeSigned(
                output = output,
                unsigned = unsigned,
                write = { target -> ApkRewriter.rewrite(input, target, replaced, session.additions, dropIf, session.streamed) },
                onWritten = {
                    phase("write")
                    onStep("sign")
                },
            )
            session.cleanUp()
            phase("sign")
            patchLog(android.util.Log.INFO, "${input.name} ${input.length() / (1024 * 1024)} MB -> total ${(System.nanoTime() - clock) / 1_000_000} ms: " + phases.filter { it.second >= 20 }.joinToString(", ") { "${it.first} ${it.second}" })
        } catch (failure: Throwable) {
            // The game is written straight into the output: what a patch that failed left there is gigabytes of nothing, and would count against the space of the next try.
            output.delete()
            throw failure
        } finally {
            unsigned.delete()
            work.deleteRecursively()
        }
    }

    /**
     * The dex that holds GamePort's hook when the APK was patched before, so patching again
     * replaces it instead of adding a second copy of the same classes.
     */
    private fun findHookDex(input: File): String? =
        // Only the few dex files are read: the local headers of the thousands of other entries are not.
        org.apache.commons.compress.archivers.zip.ZipFile.builder().setFile(input).setIgnoreLocalFileHeader(true).get().use { zip ->
            zip.entries.toList()
                .filter { DEX_ENTRY.matches(it.name) && it.size in 1..MAX_HOOK_DEX_BYTES }
                .firstOrNull { entry -> zip.getInputStream(entry).use { it.readBytes() }.contains(HOOK_MARKER) }
                ?.name
        }

    /** Searched as text of one character per byte: the string search is compiled to vector code, a loop over the bytes of every dex is not. */
    private fun ByteArray.contains(needle: ByteArray): Boolean = String(this, Charsets.ISO_8859_1).contains(String(needle, Charsets.ISO_8859_1))

    private companion object {
        val DEX_ENTRY = Regex("classes\\d*\\.dex")
        const val MAX_HOOK_DEX_BYTES = 2L * 1024 * 1024
        val HOOK_MARKER = "Lapp/gameport/hook/GamePortHookProvider;".toByteArray()
        const val MANIFEST = "AndroidManifest.xml"
        val SIGNATURE_FILE = Regex("META-INF/[^/]+\\.(SF|RSA|DSA|EC|MF)")
    }
}
