package app.gameport.core.settings

import android.content.Context
import app.gameport.core.model.Verdict
import app.gameport.core.model.VerdictBook
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the player said about each game ("it worked" / "it did not"), kept on this device. The rules are in [VerdictBook]; this keeps it, and
 * the random number that tells two players apart to the relay without telling who they are.
 */
@Singleton
class GameVerdicts @Inject constructor(@ApplicationContext context: Context, private val launches: LaunchRecords, private val runs: RunRecords) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _book = MutableStateFlow(VerdictBook.fromJson(prefs.getString(BOOK, null)))
    private val _share = MutableStateFlow(prefs.getBoolean(SHARE, true))

    val book: StateFlow<VerdictBook> = _book.asStateFlow()

    /** The player lets the answers go to the relay (see the README of the relay for what is sent). On by default. */
    val share: StateFlow<Boolean> = _share.asStateFlow()

    fun setShare(share: Boolean) {
        prefs.edit().putBoolean(SHARE, share).apply()
        _share.value = share
    }

    private val _discordName = MutableStateFlow(prefs.getString(DISCORD, null).orEmpty())

    /**
     * The Discord name the player gave with a problem report, kept so it is filled in the next time and never asked again; the player can change it there. Empty when there is none.
     * It goes with the report, to talk about it on the project's Discord (see the README of the relay), and nothing checks that it belongs to the player.
     */
    val discordName: StateFlow<String> = _discordName.asStateFlow()

    fun setDiscordName(typed: String) {
        val name = app.gameport.core.model.DiscordName.clean(typed)
        prefs.edit().putString(DISCORD, name).apply()
        _discordName.value = name
    }

    /** A random number made once, kept on this device, never shown: the relay only ever sees a salted hash of it. */
    val voterId: String
        @Synchronized get() = prefs.getString(VOTER, null)?.takeIf { it.length == 32 } ?: newVoterId().also { prefs.edit().putString(VOTER, it).apply() }

    @Synchronized
    fun update(change: (VerdictBook) -> VerdictBook) {
        val updated = change(_book.value)
        if (updated == _book.value) return
        prefs.edit().putString(BOOK, updated.toJson()).apply()
        _book.value = updated
    }

    /** [holdForReport]: the answer waits to say what became of its report (see [VerdictBook.reportStated]), so the report goes first. */
    fun answer(appId: Int, verdict: Verdict, appVersion: String, today: String, holdForReport: Boolean = false, steadiness: app.gameport.core.model.Steadiness? = null, noControls: Boolean = false) =
        update { it.answered(appId, verdict, appVersion, today, send = _share.value, holdForReport = holdForReport, steadiness = steadiness, noControls = noControls, launch = launches.inUse(appId), run = runs.last(appId), runSpoke = runs.lastSpoke(appId)) }

    /** What became of the report of [appId], one of [app.gameport.core.model.ReportStates] or null: the answer goes, or goes again, with it. */
    fun reportStated(appId: Int, state: String?) = update { it.reportStated(appId, state, send = _share.value) }

    /** Answers that waited for a report of an earlier run of GamePort are let go. */
    fun releaseHolds() = update { it.releaseHolds() }

    /** A problem reported by hand counts as "it did not work" (see [VerdictBook.reportedProblem]). */
    fun reportedProblem(appId: Int, appVersion: String, today: String) = update { it.reportedProblem(appId, appVersion, today, send = _share.value, launch = launches.inUse(appId), run = runs.last(appId), runSpoke = runs.lastSpoke(appId)) }

    /** A report sent by hand for a game that works: the answer "it worked" is kept, not turned into a failure (see [VerdictBook.reportedWorking]). */
    fun reportedWorking(appId: Int, appVersion: String, today: String, noControls: Boolean = false, controls: Set<app.gameport.core.model.Symptom> = emptySet()) = update { it.reportedWorking(appId, appVersion, today, send = _share.value, noControls = noControls, launch = launches.inUse(appId), controls = controls, run = runs.last(appId), runSpoke = runs.lastSpoke(appId)) }

    /** What the player ticked as going wrong with the answer they gave for [appId]: it goes to the relay with that answer (see [VerdictBook.withIssues]). */
    fun setIssues(appId: Int, symptoms: Set<app.gameport.core.model.Symptom>) = update { it.withIssues(appId, symptoms, send = _share.value) }

    companion object {
        private const val PREFS = "gameport_verdicts"
        private const val BOOK = "book"
        private const val SHARE = "share"
        private const val VOTER = "voter"
        private const val DISCORD = "discord"

        private fun newVoterId(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

        /** [voterId] read straight from the preferences, for the crash screen, which works without anything injected. */
        fun voterIdOf(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return prefs.getString(VOTER, null)?.takeIf { it.length == 32 } ?: newVoterId().also { prefs.edit().putString(VOTER, it).apply() }
        }

        /** The Discord name the player typed, read the same way, to take it out of a crash log. */
        fun discordNameOf(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(DISCORD, null)
    }
}
