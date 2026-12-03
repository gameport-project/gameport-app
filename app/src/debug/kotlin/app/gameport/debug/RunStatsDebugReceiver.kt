package app.gameport.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.gameport.core.install.GameInstallRepository
import app.gameport.core.model.RunStats
import app.gameport.core.sync.ReportStore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * adb shell am broadcast -n app.gameport.dev/app.gameport.debug.RunStatsDebugReceiver --ei appId <id> --es values "<13 or 15 numbers>" --ei seconds <how long the run lasted>
 * Test only. Writes what a run measured for an installed game, as the hook would have handed it over, and ends a run of that length, so the card of the last run and the advice on the
 * resolution can be seen on the game's page without playing. The numbers are those of [RunStats]: the recommended width and height, the image width and height, the median frame rate, the
 * slowest tenth, how many seconds of it, the target, the longest slow stretch, the memory peak, the least free memory, the start in seconds, when the hook last handed over, and
 * optionally the width and height GamePort gave the game for the player's choice (0 0 when nothing was chosen; left out, they are unknown as for an older hook).
 * Example, the report that led to the advice (with the image measured, which the advice needs): values "2800 2933 2800 2933 1 1 2 72 2 825 1680 3 6 0 0" seconds 41 (the whole
 * command in quotes for the shell of the device). The note of another size drawn: values "1920 1920 2700 2700 72 70 60 72 0 900 2000 5 60 2160 2160".
 * With --ez clear true, the measures of the game are forgotten instead.
 */
@AndroidEntryPoint
class RunStatsDebugReceiver : BroadcastReceiver() {
    @Inject lateinit var installer: GameInstallRepository
    @Inject lateinit var reports: ReportStore

    override fun onReceive(context: Context, intent: Intent) {
        val appId = intent.getIntExtra("appId", 0)
        val packageName = installer.installedPackage(appId)
        if (packageName == null) {
            Log.i(TAG, "app $appId: not installed")
            return
        }
        if (intent.getBooleanExtra("clear", false)) {
            reports.forgetRun(packageName)
            Log.i(TAG, "app $appId: run measures forgotten")
            return
        }
        val numbers = intent.getStringExtra("values").orEmpty().trim().split(Regex("\\s+")).map { it.toIntOrNull() }
        val stats = if (numbers.any { it == null }) null else RunStats.fromHandOver(numbers.filterNotNull().toIntArray())
        if (stats == null) {
            Log.i(TAG, "app $appId: values must be ${RunStats.OLD_FIELDS} or ${RunStats.FIELDS} numbers")
            return
        }
        reports.noteRun(packageName, stats)
        val seconds = intent.getIntExtra("seconds", 0)
        if (seconds > 0) {
            val now = System.currentTimeMillis()
            reports.launched(packageName, pid = (now % 100000).toInt(), nowMillis = now - seconds * 1000L)
            reports.left(packageName, now)
        }
        Log.i(TAG, "app $appId: run measures written, run of $seconds s")
    }

    private companion object {
        const val TAG = "GPRunStats"
    }
}
