package app.gameport.core.patch.zip

import app.gameport.core.patch.PatchSession
import app.gameport.core.patch.patchLog
import java.io.File

/** Rebuilds a patched APK, unsigned: with [FastZipRewriter], and with [ZipRewriter] for any archive the first one declines. */
internal object ApkRewriter {
    fun rewrite(
        input: File,
        output: File,
        replaced: Map<String, ByteArray>,
        stored: Map<String, ByteArray>,
        dropIf: (String) -> Boolean,
        streamed: Map<String, PatchSession.StreamedFile>,
    ) {
        val failure = runCatching { FastZipRewriter.rewrite(input, output, replaced, stored, dropIf, streamed) }.exceptionOrNull() ?: return
        patchLog(android.util.Log.WARN, "fast rewrite failed, rewriting the usual way: $failure")
        output.delete()
        ZipRewriter.rewrite(input, output, replaced, stored, dropIf, streamed)
    }
}
