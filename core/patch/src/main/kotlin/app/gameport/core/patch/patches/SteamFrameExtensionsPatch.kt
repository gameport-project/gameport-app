package app.gameport.core.patch.patches

import app.gameport.core.patch.ApkPatch
import app.gameport.core.patch.PatchAssets
import app.gameport.core.patch.PatchContext
import app.gameport.core.patch.PatchSession
import app.gameport.core.patch.json.ATTR_NAME
import app.gameport.core.patch.json.ATTR_VALUE
import app.gameport.core.patch.json.ManifestAttr
import app.gameport.core.patch.json.element
import app.gameport.core.patch.json.nameAttribute
import app.gameport.core.patch.json.named
import app.gameport.core.patch.json.takeEach
import app.gameport.core.patch.json.takeNodes
import app.gameport.core.patch.json.takeNodesEach
import com.reandroid.json.JSONArray
import com.reandroid.json.JSONObject

/**
 * Offers the Steam Frame's controller extensions to a game built with Valve's Unreal plugin for the Steam Frame, through the manifest of GamePort's OpenXR layer
 * ([XrLayerPatch], which this patch follows and whose manifest it rewrites).
 *
 * Why: the engine's input plugin skips every key of the Frame's d-pad (FrameController_*_DPad*) unless XR_EXT_dpad_binding is among the extensions it enabled, and Valve's plugin
 * only asks for that extension, and for XR_VALVE_frame_controller_interaction, as optional ones, which Unreal drops when the runtime lacks them (a Quest's and a Pico's). The actions
 * only those keys feed then have no binding, and the engine never reads them (Red Matter 2's two arrow buttons, which its tutorial waits for). The layer offers the two names and does
 * not pass them on to a runtime that lacks them (they hold no function; see the layer).
 *
 * Other builds of the plugin require these two and XR_META_performance_metrics: without all of them the engine leaves the plugin out, and with it the answer that the device is a headset. It then
 * presents to the Android window and crashes on its first frame (Sushi Ben). That third name is offered as well, and the layer answers its functions where the runtime has none.
 *
 * Cases (game x device -> what the manifest offers). The device is not one of them: what the engine does without the extensions is the game's, the same on any headset whose runtime lacks them.
 * | game                                                         | device                | offered                                                                  |
 * |--------------------------------------------------------------|-----------------------|--------------------------------------------------------------------------|
 * | Unreal game with Valve's plugin in its engine library        | any headset           | the three names (the layer drops them before a runtime that lacks them)  |
 * | Sushi Ben and its demo                                       | any headset           | the three names and XR_META_foveation_eye_tracked, dropped the same way  |
 * | Unreal game without the plugin, Unity game, any other        | any                   | nothing, the manifest stays the one of [XrLayerPatch]                    |
 * | flat game, or the layer was not added to the game            | any                   | nothing is done                                                          |
 * A runtime that already offers a name gets it passed on as it is. A second patch of an already patched game starts again from [XrLayerPatch]'s manifest, so the result is the same.
 * The patch can be left out of a patch list (the debug receiver's `--es without steam_frame_extensions`), to tell what a game owes to it.
 *
 * The engine library is the only one scanned (its name starts with libUE or libUnreal): the plugin's names are written there (see [STEAM_FRAME_PLUGIN_MARKS]), and a library of 200 MB is read once, in blocks.
 */
object SteamFrameExtensionsPatch : ApkPatch {
    override val id = "steam_frame_extensions"
    override val recommended = true
    override val locked = false

    /** What a game's libraries say about Valve's Unreal plugin for the Steam Frame: its module's name, written in the engine library that carries it. */
    internal val STEAM_FRAME_PLUGIN_MARK: ByteArray = "SteamFrameOpenXRExtension".toByteArray(Charsets.US_ASCII)

    /**
     * The names only Valve's plugin writes. A build of the plugin may not carry its module's name (STARVAULT VR did not), but its log category, the name of the extension it asks for and the
     * prefix of the keys it registers are there. Each is looked for as ASCII and as UTF-16 (Unreal's own strings are wide on Android). `XR_EXT_dpad_binding` is not among them: the engine's
     * own input plugin names it too, so every Unreal game would match. A false match costs nothing anyway: the names are offered, and the layer drops them before a runtime that lacks them.
     */
    private val STEAM_FRAME_PLUGIN_NAMES = listOf("SteamFrameOpenXRExtension", "LogSteamFrame", "XR_VALVE_frame_controller_interaction", "FrameController_")
    internal val STEAM_FRAME_PLUGIN_MARKS: List<ByteArray> =
        STEAM_FRAME_PLUGIN_NAMES.flatMap { listOf(it.toByteArray(Charsets.US_ASCII), it.toByteArray(Charsets.UTF_16LE)) }

    private const val SCAN_BLOCK = 1 shl 20

    /** True when [input] holds [needle] anywhere, read once in blocks so that a library of hundreds of megabytes is never held in memory. */
    internal fun streamContains(input: java.io.InputStream, needle: ByteArray): Boolean = streamContainsAny(input, listOf(needle))

    /** True when [input] holds at least one of [needles], in the same single pass. */
    internal fun streamContainsAny(input: java.io.InputStream, needles: List<ByteArray>): Boolean {
        if (needles.any { it.isEmpty() }) return true
        if (needles.isEmpty()) return false
        val block = ByteArray(SCAN_BLOCK)
        val longest = needles.maxOf { it.size }
        // The first byte of each needle: most of a library is skipped with one comparison.
        val firsts = BooleanArray(256).also { f -> needles.forEach { f[it[0].toInt() and 0xff] = true } }
        var kept = 0
        while (true) {
            val read = input.read(block, kept, block.size - kept)
            if (read < 0) return false
            val length = kept + read
            for (start in 0 until length) {
                if (!firsts[block[start].toInt() and 0xff]) continue
                for (needle in needles) {
                    if (start + needle.size > length) continue
                    var i = 0
                    while (i < needle.size && block[start + i] == needle[i]) i++
                    if (i == needle.size) return true
                }
            }
            // Keep the end of the block, which may hold the start of a needle, in front of the next one.
            kept = minOf(longest - 1, length)
            System.arraycopy(block, length - kept, block, 0, kept)
        }
    }

    /**
     * True when one of the game's native libraries carries Valve's Unreal plugin for the Steam Frame. A library that cannot be read (the device is short of memory while several games are
     * being worked on, an entry that fails to open) counts as carrying it: a false match costs nothing, the layer drops the names before a runtime that lacks them, whereas a miss would
     * leave the game without them for good, since nothing patches it again until the patch changes. A caller for which a false match is not free passes [ifUnreadable] false.
     */
    internal fun carriesSteamFramePlugin(session: PatchSession, ifUnreadable: Boolean = true): Boolean =
        session.paths("lib/arm64-v8a/").filter { path ->
            val name = path.substringAfterLast('/')
            name.endsWith(".so") && (name.startsWith("libUE") || name.startsWith("libUnreal"))
        }.any { path ->
            try {
                session.openFile(path)?.use { streamContainsAny(it, STEAM_FRAME_PLUGIN_MARKS) } == true
            } catch (e: Throwable) {
                android.util.Log.w("GPPatch", "the engine library $path could not be read (${e.javaClass.simpleName}): taken as ${if (ifUnreadable) "carrying" else "not carrying"} the Steam Frame plugin")
                ifUnreadable
            }
        }


    /** Application metadata the app reads: present when the game carries Valve's Unreal plugin, whether its extensions are offered or not. */
    const val META_PLUGIN = "app.gameport.steam_frame_plugin"

    /** Application metadata the app reads: present when the extensions are offered to the game. */
    const val META_OFFERED = "app.gameport.steam_frame_extensions"

    /** What this patch does for a game: [detected] it carries the plugin, [offered] its extensions are offered. */
    internal data class Decision(val detected: Boolean, val offered: Boolean)

    /**
     * Cases (the game's plugin x the device -> mark and offer). The player's choice is not one of them: the offer is declared in the layer's manifest, which cannot change without patching
     * the game again, so it is made whenever it can be, and the choice is read by the layer at every start (`GAMEPORT_XR_FRAME_DPAD`), which leaves the d-pad out when it is off.
     * - no plugin -> nothing;
     * - plugin -> detected and offered, on any headset.
     */
    internal fun decide(carriesPlugin: Boolean) = Decision(detected = carriesPlugin, offered = carriesPlugin)

    override fun apply(session: PatchSession, context: PatchContext, assets: PatchAssets) {
        if (context.isVr == false) return
        // The manifest [XrLayerPatch] has just added, which [PatchSession.readFile] does not see: it only reads what the APK came with, and a game fresh from Steam came with no layer.
        val current = (session.additions[XrLayerPatch.MANIFEST_PATH] ?: session.readFile(XrLayerPatch.MANIFEST_PATH))?.toString(Charsets.UTF_8) ?: return
        val decision = decide(carriesSteamFramePlugin(session))
        mark(session.manifest, META_PLUGIN, decision.detected)
        mark(session.manifest, META_OFFERED, decision.offered)
        if (!decision.offered) return
        // What the layer's manifest already offers (Meta's controllers, on a Pico) is kept.
        val keepsMeta = XrLayerPatch.META_CONTROLLER_EXTENSIONS.all { current.contains(it) }
        session.addFile(XrLayerPatch.MANIFEST_PATH, XrLayerPatch.manifest(offersMetaControllers = keepsMeta, offersSteamFrame = true, more = alsoRequiredBy(context.steamAppId)).toByteArray())
    }

    /**
     * Sushi Ben and its demo: their build of the plugin requires the foveation that follows the eyes too, which no Quest without eye tracking has. Offered to them alone: for the other games known
     * it is optional, and would turn on something the device does not do. The layer answers its one function with a gaze held in the middle of the view.
     */
    internal fun alsoRequiredBy(appId: Int): List<String> = if (appId in REQUIRING_EYE_FOVEATION) listOf("XR_META_foveation_eye_tracked") else emptyList()

    private val REQUIRING_EYE_FOVEATION = setOf(2419240, 2773840)

    /** Writes or takes away one mark the app reads, once. */
    internal fun mark(manifest: JSONObject, key: String, present: Boolean) {
        manifest.takeNodesEach({ named("manifest") }) {
            takeNodesEach({ named("application") }) {
                takeNodes {
                    val nodes = this ?: JSONArray()
                    nodes.takeEach<JSONObject>({ named("meta-data") && nameAttribute() == key }) { null }
                    if (present) nodes.put(element("meta-data", ManifestAttr("name", ATTR_NAME, "STRING", key), ManifestAttr("value", ATTR_VALUE, "STRING", "true")))
                    nodes
                }
            }
        }
    }
}
