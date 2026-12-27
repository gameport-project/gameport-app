package app.gameport.core.settings

import android.content.Context
import app.gameport.core.model.RunChoices
import app.gameport.core.model.RunChoicesBook
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** What the last runs of each game were started with, by package name, kept on this device (see [RunChoices]). Written once at the start of a run, then only when something of it changes. */
@Singleton
class RunRecords @Inject constructor(@ApplicationContext context: Context, private val launches: LaunchRecords) {
    private val prefs = context.getSharedPreferences("gameport_run_choices", Context.MODE_PRIVATE)
    private val books = prefs.all.mapNotNullTo(mutableListOf()) { (name, value) -> (value as? String)?.let { name to RunChoicesBook.fromJson(it) } }.toMap(HashMap())

    /** The run of [packageName] in the process [pid], or null when it is not known. */
    @Synchronized
    fun of(packageName: String, pid: Int): RunChoices? = books[packageName]?.of(pid)

    /** The last run of [appId], even one that crashed before it said it ran, or null when it is not known (see [RunChoicesBook.last]). */
    fun last(appId: Int): RunChoices? = bookOf(appId).last(launches.of(appId))

    /** Whether the last start of [appId] said it ran (see [RunChoicesBook.lastSpoke]). */
    fun lastSpoke(appId: Int): Boolean = bookOf(appId).lastSpoke(launches.of(appId))

    @Synchronized
    private fun bookOf(appId: Int): RunChoicesBook = books.values.filter { it.runs.firstOrNull()?.appId == appId }.maxByOrNull { it.runs.first().at } ?: RunChoicesBook()

    fun started(run: RunChoices) = update(run.packageName) { it.started(run) }

    fun changed(packageName: String, pid: Int, change: (RunChoices) -> RunChoices) = update(packageName) { it.changed(pid, change) }

    @Synchronized
    fun forget(packageName: String) {
        if (books.remove(packageName) != null) prefs.edit().remove(packageName).apply()
    }

    @Synchronized
    private fun update(packageName: String, change: (RunChoicesBook) -> RunChoicesBook) {
        val before = books[packageName] ?: RunChoicesBook()
        val after = change(before)
        if (after === before || after == before) return
        books[packageName] = after
        prefs.edit().putString(packageName, after.toJson()).apply()
    }
}
