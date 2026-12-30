package app.gameport.core.patch.patches

import app.gameport.core.patch.ApkPatch
import app.gameport.core.patch.PatchAssets
import app.gameport.core.patch.PatchContext
import app.gameport.core.patch.PatchSession
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32

/**
 * Keeps an Unreal game that has the fade system [SYSTEM] from fading through the compositor's color scale (`XR_KHR_composition_layer_color_scale_bias`): the engine's name for the extension is changed in
 * its library, so it is never found, the engine never enables it and `SetColorScaleAndBias` answers no.
 *
 * Why: a game may fade with that call and fall back on a mesh in front of the eyes when it answers no, while creating the mesh on its own at other moments (UnLoop VR,
 * after a level load). Where the call succeeds, the mesh is then never updated again and stays opaque for good: the game runs, with its sound and its controllers,
 * behind a black veil. Where the call fails, the mesh does the whole fade and is hidden at the end of it. The OpenXR layer cannot do this: the engine lists the
 * runtime's extensions before any layer is in the way.
 *
 * The device is not a condition: any runtime that has the extension shows the fault. The condition is the system that has the fault, found by its class name in the
 * engine library: any other game is left alone, since a game that fades with the color scale alone would cut instead of fading.
 */
object UnrealCompositorFadePatch : ApkPatch {
    override val id = "unreal_compositor_fade"
    override val recommended = true
    override val locked = false

    private const val EXTENSION = "XR_KHR_composition_layer_color_scale_bias"

    /** The engine's own string, with the zero that ends it: the same length is written back, so nothing moves in the library. */
    internal val NAME: ByteArray = "$EXTENSION\u0000".toByteArray(Charsets.US_ASCII)
    internal val HIDDEN: ByteArray = "${EXTENSION.dropLast(1)}_\u0000".toByteArray(Charsets.US_ASCII)

    /** The class of the fade system with the fault, as the engine library holds its names: in wide characters. */
    private const val SYSTEM = "FadeScreenSubsystem"
    internal val SYSTEM_NAME: ByteArray = SYSTEM.toByteArray(Charsets.UTF_16LE)

    private const val BLOCK = 1 shl 20

    override fun apply(session: PatchSession, context: PatchContext, assets: PatchAssets) {
        if (context.isVr == false) return
        session.paths("lib/arm64-v8a/").filter(::isEngine).forEach { path -> hide(session, path) }
    }

    private fun isEngine(path: String): Boolean = path.substringAfterLast('/').let { it.endsWith(".so") && (it.startsWith("libUE") || it.startsWith("libUnreal")) }

    private fun hide(session: PatchSession, path: String) {
        // What an earlier patch already made of the library is the one to start from.
        val earlier = session.streamed[path]?.file
        val open = { earlier?.inputStream() ?: session.openFile(path) }
        fun holds(text: ByteArray) = open()?.use { SteamFrameExtensionsPatch.streamContains(it, text) } == true
        // A library that cannot be read is left as it is: most games do not have the system, and their install must not fail for this patch.
        val concerned = try { holds(SYSTEM_NAME) && holds(NAME) } catch (_: Throwable) { false }
        if (!concerned) return
        val file = session.tempFile("unreal")
        val crc = CRC32()
        var size = 0L
        file.outputStream().buffered(BLOCK).use { out ->
            open()!!.use { input ->
                size = replace(input, object : OutputStream() {
                    override fun write(b: Int) {
                        out.write(b)
                        crc.update(b)
                    }

                    override fun write(b: ByteArray, off: Int, len: Int) {
                        out.write(b, off, len)
                        crc.update(b, off, len)
                    }
                })
            }
        }
        session.replaceFileWithFile(path, file, size, crc.value)
    }

    /** Copies [input] to [output] with every [NAME] written as [HIDDEN], block by block; returns the number of bytes written. */
    internal fun replace(input: InputStream, output: OutputStream, blockSize: Int = BLOCK): Long {
        val block = ByteArray(maxOf(blockSize, NAME.size * 2))
        var kept = 0
        var written = 0L
        while (true) {
            val read = input.read(block, kept, block.size - kept)
            val length = kept + maxOf(read, 0)
            var start = 0
            while (start <= length - NAME.size) {
                if (matches(block, start)) {
                    HIDDEN.copyInto(block, start)
                    start += NAME.size
                } else {
                    start++
                }
            }
            // The end of the block may hold the start of a name: it waits for the next one.
            kept = if (read < 0) 0 else minOf(NAME.size - 1, length)
            output.write(block, 0, length - kept)
            written += length - kept
            if (read < 0) return written
            block.copyInto(block, 0, length - kept, length)
        }
    }

    private fun matches(block: ByteArray, at: Int): Boolean {
        for (i in NAME.indices) if (block[at + i] != NAME[i]) return false
        return true
    }
}
