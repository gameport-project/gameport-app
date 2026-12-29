package app.gameport.core.patch.patches

import app.gameport.core.patch.ApkPatch
import app.gameport.core.patch.PatchAssets
import app.gameport.core.patch.PatchContext
import app.gameport.core.patch.PatchSession

/**
 * Gives a game that loads Meta's OpenXR loader (`libopenxr_loader_meta.so`) Khronos' own loader in its place, under the same name (the game loads it by name), in two cases.
 *
 * On a headset that is not a Quest: the Meta library is a small stub that hands over to the loader of the Quest's system, which does not exist elsewhere, so the runtime is not found and
 * the game stays black.
 *
 * On a Quest: some Meta loaders cannot load an API layer the game ships, so GamePort's layer is silently left out. A game built with Valve's plugin for the Steam Frame then lacks the
 * extensions the plugin requires, and quits a few seconds after its start (Metro Awakening). Only such a game is touched: the others run without the layer as they did.
 */
object MetaLoaderStubPatch : ApkPatch {
    override val id = "meta_loader_stub"
    override val recommended = true
    override val locked = false

    const val LIBRARY_PATH = "lib/arm64-v8a/libopenxr_loader_meta.so"

    /** The folder a loader reads the API layers of the APK from: a loader that does not name it cannot load one. */
    private val LAYER_FOLDER_MARKER = "implicit.d".toByteArray()

    override fun apply(session: PatchSession, context: PatchContext, assets: PatchAssets) {
        val shipped = session.readFile(LIBRARY_PATH) ?: return
        if (!wanted(context, shipped) { SteamFrameExtensionsPatch.carriesSteamFramePlugin(session, ifUnreadable = false) }) return
        val replacement = runCatching { assets.xrLoader?.open()?.use { it.readBytes() } }.getOrNull() ?: return
        // Never trade a loader for one that is not recent itself, or that cannot load the layer either.
        if (!XrLoaderPatch.isRecent(replacement) || !loadsLayers(replacement)) return
        session.addFile(LIBRARY_PATH, replacement)
    }

    /**
     * Cases (device x the game's loader x Valve's plugin -> replaced). A flat game and an unknown device are never touched.
     * - not a Quest: a loader that is not recent is replaced;
     * - Quest: replaced only when the loader cannot load a layer and the game carries the plugin. [carriesPlugin] reads the engine library, so it is asked last.
     */
    internal fun wanted(context: PatchContext, shipped: ByteArray, carriesPlugin: () -> Boolean): Boolean = when {
        context.isVr == false || context.deviceFamily == null -> false
        context.deviceFamily != "meta" -> !XrLoaderPatch.isRecent(shipped)
        else -> !loadsLayers(shipped) && carriesPlugin()
    }

    internal fun loadsLayers(library: ByteArray): Boolean = SteamFrameExtensionsPatch.streamContains(library.inputStream(), LAYER_FOLDER_MARKER)
}
