package app.gameport.whatsnew

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import app.gameport.core.sync.PrepareResult
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gameport.core.model.AuthState
import app.gameport.core.model.Reached
import app.gameport.core.model.Symptom
import app.gameport.core.model.Verdict
import app.gameport.core.settings.GameVerdicts
import app.gameport.core.steam.SteamAuthRepository
import app.gameport.core.steam.SteamLibraryRepository
import app.gameport.core.sync.ProblemReporter
import app.gameport.core.sync.ReportDescription
import app.gameport.core.sync.ReportSender
import app.gameport.core.sync.ReportStatus
import app.gameport.core.sync.state
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The game the player is asked about, and whether the answer will be sent to the project. */
data class VerdictQuestion(val appId: Int, val name: String, val shared: Boolean, val cover: app.gameport.core.model.Art, val incompatible: Boolean = false)

/** Why a negative answer is not counted: GamePort is not up to date ([UPDATE_APP], the game is then patched again after the update), the game is being patched again ([PATCHING]), or it is behind and could not be patched now ([PATCH_LATER]: it is running, or something else is going on). */
enum class StaleKind { UPDATE_APP, PATCHING, PATCH_LATER }

data class StaleNotice(val appId: Int, val name: String, val kind: StaleKind, val failed: Boolean = false)

/** Where the notice sends the player: the page of a game (its patch is shown there), or the page of the updates of GamePort. Set by the app that holds the navigation. */
class VerdictNavigation(val openGame: (Int) -> Unit, val openUpdates: () -> Unit)

val LocalVerdictNavigation = androidx.compose.runtime.staticCompositionLocalOf<VerdictNavigation?> { null }

/** A run shorter than this says little in its files: the report asks what was seen. */
private const val SHORT_RUN_SECONDS = 60L

private const val SAVE_TIMEOUT_MS = 90_000L

/**
 * The window that follows the answer "it did not work": what became of the technical report, and the two ways to take it. [status] is null while the
 * report is being made. [busy] is true while the player's own request is being dealt with.
 */
data class ReportFollowUp(
    val appId: Int,
    val status: ReportStatus?,
    val busy: Boolean = false,
    val savedName: String? = null,
    val saveFailed: Boolean = false,
    val offlineOnly: Boolean = false,
    /** The game works but its controls do not: the report goes by itself, with its libraries, and the window only says it is being sent. */
    val automatic: Boolean = false,
    val describedAndSent: Boolean = false,
    /** The run that just ended lasted under a minute: what the player saw says more than the files then. */
    val shortRun: Boolean = false,
    /** The report is made and kept on the device, not sent yet: it goes with the answer when the player is done. */
    val ready: Boolean = false,
    /** The report and the answer have gone (or are kept for the next start): closing the window sends nothing more. */
    val delivered: Boolean = false,
    /** The box that adds the game's libraries to the report is ticked. */
    val withLibraries: Boolean = false,
    /** Why the report could not be made: the window says it and offers another try. */
    val failure: PrepareResult? = null,
    /** The player asked to send and it is under way: closing the window must not send a second time. */
    val sending: Boolean = false,
)

/**
 * Asks, once a game has closed, whether it worked. The game waits in [GameVerdicts] (see `VerdictAsker`) until GamePort is on screen and the
 * other windows are closed. Only a game of the library can be asked about, so its name can be shown.
 */
@HiltViewModel
class VerdictAskViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    auth: SteamAuthRepository,
    private val library: SteamLibraryRepository,
    private val verdicts: GameVerdicts,
    private val reports: ReportSender,
    private val reporter: ProblemReporter,
    private val expansionVerifier: app.gameport.core.sync.ExpansionVerifier,
    private val incompatibleGames: app.gameport.core.settings.IncompatibleGames,
    private val installer: app.gameport.core.install.GameInstallRepository,
    private val updater: app.gameport.core.install.AppUpdater,
    device: app.gameport.core.device.DeviceProfile,
) : ViewModel() {
    /** "The game works, but not the controls" only makes sense where there are controllers to map (a device with VR). */
    val offersNoControls: Boolean = device.isHeadset

    private val version: String get() = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    private val today: String get() = LocalDate.now().toString()

    val question: StateFlow<VerdictQuestion?> = combine(auth.authState, library.observeLibrary(), verdicts.book, verdicts.share) { authState, loaded, book, share ->
        if (authState !is AuthState.SignedIn) null
        else loaded.games.filter { it.appId in book.pending }.minByOrNull { it.name.lowercase() }?.let { VerdictQuestion(it.appId, it.name, share, it.capsuleArt, incompatible = incompatibleGames.list.game(it.appId) != null) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _followUp = MutableStateFlow<ReportFollowUp?>(null)
    val followUp: StateFlow<ReportFollowUp?> = _followUp.asStateFlow()

    /** The Discord name kept from an earlier answer: it fills the field of the window, and goes with the answers to talk about them on the Discord. */
    val discordName: StateFlow<String> = verdicts.discordName

    /** What is being done for the report of each game. */
    val reportSteps = reports.steps

    /** Changes the window of [appId] only: a slower report of another game must not mark this one. */
    private fun followUpOf(appId: Int, change: (ReportFollowUp) -> ReportFollowUp) = _followUp.update { if (it?.appId == appId) change(it) else it }

    fun onDiscordName(typed: String) = verdicts.setDiscordName(typed)

    /** The libraries that would go with the report of this game (null when it is not installed). */
    suspend fun librariesPlan(appId: Int) = gameOf(appId)?.let { reports.librariesPlan(it) }

    /** The box that adds the game's libraries to the report was ticked or cleared. */
    fun onLibraries(on: Boolean) = _followUp.update { it?.copy(withLibraries = on) }

    /** Whether the libraries go: the box is ticked and a Discord name is there, which the project needs to talk about them. */
    private fun librariesGo(current: ReportFollowUp) = current.withLibraries && app.gameport.core.model.DiscordName.clean(verdicts.discordName.value).isNotEmpty()

    /**
     * What stands in the way of a negative answer meaning something: GamePort itself is behind (a newer version fixes much of what goes wrong), or the game was patched by an older one.
     * The answer is then not counted and no report goes: the player is told, and the question comes back at the end of the next run.
     */
    private val _stale = MutableStateFlow<StaleNotice?>(null)
    val stale: StateFlow<StaleNotice?> = _stale.asStateFlow()

    /** Games patched again on purpose after a negative answer in this session: a patch that did not take must not keep their answers from ever counting. */
    private val patchedOnPurpose = mutableSetOf<Int>()

    fun onStaleClosed() { _stale.value = null }

    /** The button of the notice of a game that could not be patched at once: patches it now. True when the patch started; false keeps the notice, which then says it did not. */
    fun onPatchNow(appId: Int): Boolean {
        val started = installer.repatchStarted(appId)
        if (started) {
            patchedOnPurpose += appId
            _stale.value = null
        } else {
            _stale.update { it?.copy(failed = true) }
        }
        return started
    }

    fun onUpdateApp() {
        updater.update()
        _stale.value = null
    }

    /** [noControls]: the game worked but its controls did not (the verdict is "it worked", and the answer carries that one code). */
    fun onAnswer(verdict: Verdict, noControls: Boolean = false) {
        val asked = question.value ?: return
        val noControlsAnswer = noControls && verdict == Verdict.WORKS
        if (verdict != Verdict.WORKS || noControlsAnswer) {
            // A second press while the first is being looked at does nothing.
            if (checkingStale) return
            checkingStale = true
            viewModelScope.launch {
                try {
                    val notice = staleNotice(asked.appId, asked.name)
                    if (notice != null) {
                        // Nothing is counted nor sent: the game is tried again once GamePort is up to date and the game patched.
                        verdicts.update { it.setAside(asked.appId) }
                        _stale.value = notice
                    } else {
                        answer(asked, verdict, noControlsAnswer)
                    }
                } finally {
                    checkingStale = false
                }
            }
            return
        }
        answer(asked, verdict, noControlsAnswer)
    }

    @Volatile private var checkingStale = false

    /**
     * The notice to give instead of counting a negative answer, or null when it can be counted. GamePort behind comes first (the patch of a newer one is the one to have), and only where it can
     * update itself (a development build cannot, so it never holds an answer back for that). A game behind is patched again at once when that can start; otherwise the notice says it is to be done.
     */
    private suspend fun staleNotice(appId: Int, name: String): StaleNotice? {
        val state = updater.state.value
        val newer = when (state) {
            is app.gameport.core.model.AppUpdateState.Available, is app.gameport.core.model.AppUpdateState.Downloading, is app.gameport.core.model.AppUpdateState.Installing -> true
            is app.gameport.core.model.AppUpdateState.Failed -> state.release != null
            else -> false
        }
        if (newer && updater.canUpdateInPlace) return StaleNotice(appId, name, StaleKind.UPDATE_APP)
        val behind = try {
            installer.observePatchOutdated(appId).first()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        // A game already patched again on purpose and still behind: the patch did not take, its answer counts.
        if (!behind || appId in patchedOnPurpose) return null
        // A game that is being played again is not touched.
        if (appId in verdicts.book.value.openRuns) return StaleNotice(appId, name, StaleKind.PATCH_LATER)
        return if (installer.repatchStarted(appId)) {
            patchedOnPurpose += appId
            StaleNotice(appId, name, StaleKind.PATCHING)
        } else StaleNotice(appId, name, StaleKind.PATCH_LATER)
    }

    private fun answer(asked: VerdictQuestion, verdict: Verdict, noControlsAnswer: Boolean) {
        // A game that did not work, whose online part does not, or whose controls do not, leaves something to look at in the report: the report goes first, and the answer waits to say what became of it.
        val withReport = verdict == Verdict.FAILS || verdict == Verdict.OFFLINE_ONLY || noControlsAnswer
        // How steadily the run went and what it measured, read when the player answers (counted by the hook of GamePort in the game, see `Steadiness`): sent only when they share, and nothing in it says who played.
        val steady = if (asked.shared) reporter.lastRunSteadiness(asked.appId) else null
        verdicts.answer(asked.appId, verdict, version, today, holdForReport = withReport, steadiness = steady, noControls = noControlsAnswer)
        if (noControlsAnswer) sendControlsReport(asked.appId)
        else if (withReport) prepareReport(asked.appId, offlineOnly = verdict == Verdict.OFFLINE_ONLY)
    }

    /**
     * "Works, but not the controls": nothing to fill in. The report is made and sent at once with the game's libraries (the Discord name kept in the settings goes with them; without one,
     * or when they cannot go, the plain report goes), and the answer leaves with what became of it. The window only says the report is being sent, then closes by itself.
     */
    private fun sendControlsReport(appId: Int) {
        _followUp.value = ReportFollowUp(appId, status = null, automatic = true)
        viewModelScope.launch {
            val symptoms = setOf(Symptom.NO_CONTROLS)
            // Whatever goes wrong while the report is made or sent, the answer is let go and the window ends: it never stays on "sending".
            val status = if (!verdicts.share.value) ReportStatus.OFF
            else runCatching { gameOf(appId)?.let { reports.sendByHand(it, symptoms = symptoms, withLibraries = true) } }.getOrNull() ?: ReportStatus.UNAVAILABLE
            verdicts.reportStated(appId, status.state())
            followUpOf(appId) { it.copy(status = status, delivered = true) }
        }
    }

    /**
     * "It did not work", or "works offline only": the report is made from the run that just ended and kept on the device. Nothing goes yet: the answer is held, and the player says what
     * went wrong in the window that opens. The answer and the report leave together, once, when the player sends the report or closes the window ([onSendReport], [onCloseReport]),
     * with what was ticked and written. When no report can be made, the answer is let go at once, saying so.
     */
    private fun prepareReport(appId: Int, offlineOnly: Boolean) {
        _followUp.value = ReportFollowUp(appId, status = null, offlineOnly = offlineOnly, shortRun = reporter.lastRunSeconds(appId)?.let { it < SHORT_RUN_SECONDS } == true)
        // A game that does not work may have lost its large files since it was last looked at: it is looked at again, and a card says so on its page.
        viewModelScope.launch { expansionVerifier.recheck(appId) }
        makeReport(appId, offlineOnly)
    }

    private fun makeReport(appId: Int, offlineOnly: Boolean, retry: Boolean = false) {
        viewModelScope.launch {
            val result = gameOf(appId)?.let { reports.prepareAfterFailure(it, trigger = if (offlineOnly) "vote:offline-only" else "vote:fails", retry = retry) } ?: PrepareResult.Unavailable
            if (result == PrepareResult.Ready) {
                followUpOf(appId) { it.copy(ready = true) }
            } else {
                verdicts.reportStated(appId, ReportStatus.UNAVAILABLE.state())
                followUpOf(appId) { it.copy(status = ReportStatus.UNAVAILABLE, failure = result, delivered = true) }
            }
        }
    }

    fun onRetryReport() {
        val current = _followUp.value?.takeIf { !it.busy && it.failure != null } ?: return
        _followUp.value = current.copy(status = null, failure = null, ready = false, delivered = false)
        makeReport(current.appId, current.offlineOnly, retry = true)
    }

    private suspend fun gameOf(appId: Int) = library.observeLibrary().first().games.firstOrNull { it.appId == appId }

    /**
     * The player sends the report. With a description, the report is made again with it and replaces the one that went first (the relay keeps one
     * report for a player and a game); without one, the report that was made goes.
     */
    fun onSendReport(description: String, symptoms: Set<Symptom>, reached: Reached?) {
        val current = _followUp.value?.takeIf { !it.busy } ?: return
        _followUp.value = current.copy(busy = true, sending = true, failure = null)
        // What went wrong goes with the answer itself, so that it can be counted (the report keeps the detail).
        verdicts.setIssues(current.appId, symptoms)
        val libraries = librariesGo(current)
        val detailed = ReportDescription.of(description) != null || symptoms.isNotEmpty() || libraries || reached != null
        viewModelScope.launch {
            var notMade: PrepareResult? = null
            val status = if (!detailed) reports.sendNow(current.appId)
            else gameOf(current.appId)?.let { reports.sendByHand(it, description = description, symptoms = symptoms, withLibraries = libraries, reached = reached ?: Reached.OFFLINE_ONLY.takeIf { current.offlineOnly }) { problem -> notMade = problem } } ?: ReportStatus.UNAVAILABLE
            // What was written could not be put in a report: it is said, the answer stays held, and another try or closing the window sends it.
            if (notMade != null && _followUp.value?.appId != current.appId) {
                // The window was closed meanwhile: the answer is let go here, with the report made before when there is one.
                verdicts.reportStated(current.appId, (if (reports.isKept(current.appId)) reports.sendNow(current.appId) else ReportStatus.UNAVAILABLE).state())
            } else if (notMade != null) followUpOf(current.appId) { it.copy(status = ReportStatus.UNAVAILABLE, failure = notMade, busy = false, sending = false) }
            else {
                // The answer, held until now, leaves with what became of the report: one answer, once.
                verdicts.reportStated(current.appId, status.state())
                followUpOf(current.appId) { it.copy(status = status, busy = false, sending = false, delivered = true, describedAndSent = it.describedAndSent || (detailed && (status == ReportStatus.SENT || status == ReportStatus.WAITING))) }
            }
        }
    }

    fun onDownloadReport(description: String, symptoms: Set<Symptom>, reached: Reached?) {
        val current = _followUp.value?.takeIf { !it.busy } ?: return
        _followUp.value = current.copy(busy = true, saveFailed = false)
        verdicts.setIssues(current.appId, symptoms)
        viewModelScope.launch {
            val saving = viewModelScope.async { runCatching { gameOf(current.appId)?.let { reporter.save(it, description = description, symptoms = symptoms, reached = reached ?: Reached.OFFLINE_ONLY.takeIf { current.offlineOnly }) } } }
            val saved = withTimeoutOrNull(SAVE_TIMEOUT_MS) { saving.await() }?.getOrNull()
            followUpOf(current.appId) { it.copy(busy = false, savedName = saved?.fileName, saveFailed = saved == null) }
        }
    }

    /**
     * Closing the window is how the player is done: when the report and the answer have not gone yet, they go now, once, with what was ticked and written (the report is made again
     * with it). When the player lets nothing go (sending is off in Settings), the report stays on the device and the answer is let go without it.
     */
    fun onCloseReport(description: String, symptoms: Set<Symptom>, reached: Reached?) {
        val current = _followUp.value
        _followUp.value = null
        // A sending under way states its own result; after a report that could not be made, what was written is still tried.
        if (current == null || current.sending || (current.delivered && current.failure == null)) return
        verdicts.setIssues(current.appId, symptoms)
        val libraries = librariesGo(current)
        val written = ReportDescription.of(description) != null || symptoms.isNotEmpty() || libraries || reached != null
        viewModelScope.launch {
            val status = when {
                !verdicts.share.value -> ReportStatus.OFF
                written -> (gameOf(current.appId)?.let { reports.sendByHand(it, description = description, symptoms = symptoms, withLibraries = libraries, reached = reached ?: Reached.OFFLINE_ONLY.takeIf { current.offlineOnly }) } ?: ReportStatus.UNAVAILABLE).let { if (it == ReportStatus.UNAVAILABLE && reports.isKept(current.appId)) reports.sendNow(current.appId) else it }
                // Waits for a report still being made for this game, then sends it.
                else -> reports.sendNow(current.appId)
            }
            verdicts.reportStated(current.appId, status.state())
        }
    }

    fun onLater() {
        val asked = question.value ?: return
        verdicts.update { it.dismissed(asked.appId, version, today) }
    }
}
