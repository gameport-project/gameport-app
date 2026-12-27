package app.gameport.core.sync

import app.gameport.core.model.Symptom

/** Cuts from a report what no investigation ever used, so that what matters is not buried and the report stays small. */
object NoiseTrimmer {
    private val systemRoots = listOf("/system/", "/apex/", "/system_ext/", "/product/", "/vendor/", "/odm/", "/dev/", "/proc/", "/sys/", "/memfd:", "/metadata/", "/linkerconfig/")
    private val dataEndings = listOf(".vdex", ".odex", ".art", ".oat", ".dex", ".ttf", ".ttc", ".otf", ".jar", ".apk", ".arsc", ".prof", ".idsig", ".flm", ".dat", ".map")
    private val keep = listOf("gameport", "openxr", "vulkan", "oculus", "meta", "pico", "steam", "xr_", "libunreal", "libue4", "libunity", "libil2cpp", "libmain", "libgodot", "libovr", "vrapi", "libvr", "libegl", "libgles")
    private const val MAX_KEPT = 250

    /**
     * The list of the files the game process holds in memory, without the system's own (the fonts, the runtime, the vendor drivers: they are the same on every device of a model and never told
     * anything), except the ones that name a runtime, an engine or GamePort's own pieces. What was left out is counted by folder.
     */
    fun loadedLibraries(text: String): String {
        if (text.isBlank() || text.startsWith("(")) return text
        val kept = mutableListOf<String>()
        val dropped = linkedMapOf<String, Int>()
        for (line in text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }) {
            val lower = line.lowercase()
            val system = systemRoots.any { line.startsWith(it) }
            val data = dataEndings.any { lower.endsWith(it) }
            val interesting = keep.any { lower.contains(it) }
            if ((system || data) && !(interesting && lower.endsWith(".so"))) {
                val folder = if (data && !system) "game files (apk, dex, fonts, caches)" else line.split('/').filter { it.isNotEmpty() }.firstOrNull()?.let { "/$it" } ?: "?"
                dropped[folder] = (dropped[folder] ?: 0) + 1
            } else kept += line
        }
        return buildString {
            kept.take(MAX_KEPT).forEach { appendLine(it) }
            if (kept.size > MAX_KEPT) appendLine("... ${kept.size - MAX_KEPT} more kept entries cut")
            if (dropped.isNotEmpty()) appendLine("(left out as standard system or data files: " + dropped.entries.joinToString(", ") { "${it.value} in ${it.key}" } + ")")
        }
    }

    /** The system features of interest as one line, without the prefix every one of them carries. */
    fun featuresLine(names: Collection<String>): String =
        names.sorted().joinToString(", ") { it.removePrefix("android.hardware.").removePrefix("android.software.") }

    private val withoutHang = setOf(Symptom.NO_CONTROLS, Symptom.CONTROLS_NOTHING, Symptom.CONTROLS_BUTTON, Symptom.CONTROLS_HANDS, Symptom.NO_SOUND, Symptom.NO_ONLINE, Symptom.SLOW, Symptom.NO_PASSTHROUGH, Symptom.VISUAL)

    /**
     * Whether the lists of what each thread was doing (threads.txt, the stacks of the diagnostics) are worth sending: they tell where a game hangs or stops answering, and nothing about
     * a game that works with a control, a sound or a look gone wrong. They stay when nothing was ticked, when the game closes, hangs, shows nothing or is described as other, and when
     * a recent end of the process was a crash, a hang, or the system stopping it.
     */
    fun wantsThreads(symptoms: Set<Symptom>, previousExit: String): Boolean {
        if (symptoms.isEmpty()) return true
        if (symptoms.any { it !in withoutHang }) return true
        return previousExit.lineSequence().take(3).any { line ->
            line.contains("reason=ANR") || line.contains("reason=CRASH") || line.contains("reason=SIGNALED") || line.contains("reason=INITIALIZATION_FAILURE") || line.contains("reason=LOW_MEMORY")
        }
    }
}
