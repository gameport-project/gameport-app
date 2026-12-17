package app.gameport.core.patch

/** Writes to the system log, under the tag of the patcher's timings. Where there is no system log (the unit tests on a computer) it says nothing. */
internal fun patchLog(priority: Int, message: String) {
    runCatching { android.util.Log.println(priority, "GPPatchTime", message) }
}
