package app.gameport.core.patch.patches

import app.gameport.core.model.WorkaroundMode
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
 * A Unity game can carry Meta's mixed reality scripts (the MR Utility Kit) without the native library they call, Meta's OVRPlugin: the build made for another
 * headset leaves it out. The scripts then ask for it at every update and the game raises an exception forty times a second, which makes it stutter (seen in
 * Archery Pro with James: no lost frames, but an uneven picture; gone once the library answers).
 *
 * This puts a stand-in in the game that answers "not initialized" to what those scripts ask, which is what the real library would say without Meta's runtime. It is
 * only added to a game that has no OVRPlugin of its own, so a game that has the real one is never touched. It is given when the game carries the kit, when the developer's list
 * names the game (a workaround of the relay, [app.gameport.core.model.OvrPluginStandIn.ID]), or when the player turned it on; and it can be turned off for a game (a game patched
 * again without it has it taken away, when it is the one GamePort gave).
 */
object OvrPluginStandInPatch : ApkPatch {
    override val id = "ovrplugin_stand_in"
    override val recommended = true
    override val locked = false

    const val LIBRARY_PATH = "lib/arm64-v8a/libOVRPlugin.so"

    /** The native part of Meta's MR Utility Kit: the sign that the game carries the scripts that call OVRPlugin. */
    const val KIT_PATH = "lib/arm64-v8a/libmrutilitykitshared.so"

    /** Application metadata the hook reads: present when this patch gave the game the stand-in. */
    const val META_KEY = "app.gameport.ovrplugin_stand_in"

    override fun apply(session: PatchSession, context: PatchContext, assets: PatchAssets) {
        if (context.isVr == false) return
        val standIn = runCatching { assets.ovrPlugin?.open()?.use { it.readBytes() } }.getOrNull() ?: return
        val present = session.hasFile(LIBRARY_PATH)
        // A game patched again starts from the APK already patched: the library is ours when it is the stand-in byte for byte, or when the game carries the mark
        // written with it (the stand-in of an earlier version of GamePort).
        val same = present && session.readFile(LIBRARY_PATH)?.contentEquals(standIn) == true
        val ours = same || (present && marked(session.manifest))
        val needed = session.hasFile(KIT_PATH) || context.ovrPluginListed
        val action = decide(hasLibrary = present, holdsOurs = ours, needed = needed, mode = context.ovrPluginStandIn, byChoice = chosen(session.manifest))
        when (action) {
            Action.GIVE -> session.addFile(LIBRARY_PATH, standIn)
            Action.KEEP -> if (!same) session.addFile(LIBRARY_PATH, standIn)
            Action.TAKE_AWAY -> session.removeFile(LIBRARY_PATH)
            Action.NOTHING -> Unit
        }
        mark(session.manifest, action == Action.GIVE || action == Action.KEEP, byChoice = !needed && context.ovrPluginStandIn == WorkaroundMode.ON)
    }

    /** The value of the mark when only the player's choice gave the stand-in: going back to automatic then takes it away. */
    private const val BY_CHOICE = "chosen"

    internal fun marked(manifest: JSONObject): Boolean = manifest.toString().contains(META_KEY)

    /** Whether the mark says that only the player's choice gave the stand-in. */
    internal fun chosen(manifest: JSONObject): Boolean {
        var found = false
        manifest.takeNodesEach({ named("manifest") }) {
            takeNodesEach({ named("application") }) {
                takeNodes {
                    this?.let { nodes ->
                        for (index in 0 until nodes.length()) {
                            val node = nodes.optJSONObject(index) ?: continue
                            if (node.named("meta-data") && node.nameAttribute() == META_KEY && node.toString().contains("\"$BY_CHOICE\"")) found = true
                        }
                    }
                    this
                }
            }
        }
        return found
    }

    internal enum class Action { GIVE, KEEP, TAKE_AWAY, NOTHING }

    /**
     * What to do with the game: give it the stand-in ([needed], or turned on, and no library), keep the one it holds from an earlier pass, take that one away (turned off, or
     * back to automatic when only the player's choice had given it), or nothing. In automatic, one given for another reason is kept even when nothing asks for it any more: a list
     * that could not be read must never take a game's stand-in away. A library the game came with is never touched, nor counted as ours.
     */
    internal fun decide(hasLibrary: Boolean, holdsOurs: Boolean, needed: Boolean, mode: WorkaroundMode, byChoice: Boolean = false): Action = when {
        holdsOurs -> if (mode == WorkaroundMode.OFF || (mode == WorkaroundMode.AUTO && byChoice && !needed)) Action.TAKE_AWAY else Action.KEEP
        hasLibrary -> Action.NOTHING
        mode.applies(needed) -> Action.GIVE
        else -> Action.NOTHING
    }

    /** Writes or takes away the mark the hook reads, once. */
    internal fun mark(manifest: JSONObject, present: Boolean, byChoice: Boolean = false) {
        manifest.takeNodesEach({ named("manifest") }) {
            takeNodesEach({ named("application") }) {
                takeNodes {
                    val nodes = this ?: JSONArray()
                    nodes.takeEach<JSONObject>({ named("meta-data") && nameAttribute() == META_KEY }) { null }
                    if (present) nodes.put(element("meta-data", ManifestAttr("name", ATTR_NAME, "STRING", META_KEY), ManifestAttr("value", ATTR_VALUE, "STRING", if (byChoice) BY_CHOICE else "true")))
                    nodes
                }
            }
        }
    }
}
