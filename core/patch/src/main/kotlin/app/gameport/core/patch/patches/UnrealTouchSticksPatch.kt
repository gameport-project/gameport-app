package app.gameport.core.patch.patches

import app.gameport.core.patch.ApkPatch
import app.gameport.core.patch.PatchAssets
import app.gameport.core.patch.PatchContext
import app.gameport.core.patch.PatchSession

/**
 * Keeps an Unreal game in VR from drawing its phone touch sticks (two grey rings at the bottom of the view, Metro Awakening). Unreal draws them on Android unless its command line says a
 * joystick is there (`-joystick`); the command line is the one the APK carries. A flat game, on a phone or a tablet, needs the sticks and is left alone.
 */
object UnrealTouchSticksPatch : ApkPatch {
    override val id = "unreal_touch_sticks"
    override val recommended = true
    override val locked = false

    /** Unreal 5 and Unreal 4 each have their own name for it. */
    val COMMAND_LINE_PATHS = listOf("assets/UECommandLine.txt", "assets/UE4CommandLine.txt")

    private const val SWITCH = "-joystick"

    override fun apply(session: PatchSession, context: PatchContext, assets: PatchAssets) {
        if (context.isVr == false || context.deviceFamily == null) return
        for (path in COMMAND_LINE_PATHS) {
            val line = session.readFile(path)?.toString(Charsets.UTF_8) ?: continue
            withSwitch(line)?.let { session.addFile(path, it.toByteArray(Charsets.UTF_8)) }
        }
    }

    /** [line] with the switch at its end, or null when it already has it. */
    internal fun withSwitch(line: String): String? {
        val trimmed = line.trim()
        if (trimmed.split(Regex("\\s+")).any { it.equals(SWITCH, ignoreCase = true) }) return null
        return if (trimmed.isEmpty()) SWITCH else "$trimmed $SWITCH"
    }
}
