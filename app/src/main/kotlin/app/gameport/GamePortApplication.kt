package app.gameport

import android.app.Application
import app.gameport.core.sync.AppCrashLog
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

@HiltAndroidApp
class GamePortApplication : Application() {
    @Inject lateinit var achievements: Lazy<app.gameport.core.sync.AchievementNotifier>
    @Inject lateinit var steamAchievements: Lazy<app.gameport.core.sync.SteamAchievementSync>
    @Inject lateinit var steamScores: Lazy<app.gameport.core.sync.SteamScoreSync>
    @Inject lateinit var officialClient: Lazy<app.gameport.core.install.OfficialClientFiles>
    @Inject lateinit var officialClientSender: Lazy<app.gameport.core.sync.OfficialClientSender>
    @Inject lateinit var saveCatchUp: Lazy<app.gameport.core.sync.SaveCatchUp>
    @Inject lateinit var connectionKeeper: Lazy<app.gameport.core.sync.ConnectionKeeper>
    @Inject lateinit var verdictSender: Lazy<app.gameport.core.sync.VerdictSender>
    @Inject lateinit var portVotes: Lazy<app.gameport.core.sync.PortVotes>
    @Inject lateinit var controllerFeedbackSender: Lazy<app.gameport.core.sync.ControllerFeedbackSender>
    @Inject lateinit var reportSender: Lazy<app.gameport.core.sync.ReportSender>
    @Inject lateinit var compat: Lazy<app.gameport.core.sync.CompatRepository>
    @Inject lateinit var gameDefaults: Lazy<app.gameport.core.settings.GameDefaults>
    @Inject lateinit var verdictAsker: Lazy<app.gameport.core.sync.VerdictAsker>
    @Inject lateinit var expansionVerifier: Lazy<app.gameport.core.sync.ExpansionVerifier>
    @Inject lateinit var playerRequests: Lazy<app.gameport.core.sync.PlayerRequestsRepository>
    @Inject lateinit var library: Lazy<app.gameport.core.steam.SteamLibraryRepository>

    @Inject lateinit var auth: Lazy<app.gameport.core.steam.SteamAuthRepository>

    private var servicesStarted = false

    // The very first moment of the process: the crash log of GamePort is set up before anything that could fail.
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        AppCrashLog.attach(base)
    }

    override fun onCreate() {
        super.onCreate()
        AppCrashLog.watch(this)
        // When GamePort keeps ending before its home screen, none of what follows is started: the crash screen must not depend on it.
        if (!AppCrashLog.recovery) startServices()
    }

    /** Everything GamePort does on its own once it runs. */
    fun startServices() {
        if (servicesStarted) return
        servicesStarted = true
        // The crash log is told the account's name, to take it out of what it writes: it never asks for it itself.
        MainScope().launch {
            auth.get().authState.collect { state -> (state as? app.gameport.core.model.AuthState.SignedIn)?.let { AppCrashLog.accountKnown(it.account.displayName) } }
        }
        // A headset stops GamePort when a game is left, which removes its notifications: the achievements not yet removed come back.
        achievements.get().restore()
        // Achievements waiting to be added to the Steam account are sent as soon as Steam can be reached.
        steamAchievements.get().start()
        // The same goes for the scores of the leaderboards.
        steamScores.get().start()
        officialClient.get().follow()
        // Saves of a game played without a connection are sent once Steam can be reached again.
        saveCatchUp.get().start()
        // Quitting GamePort closes its connection to Steam too (see [ConnectionKeeper]).
        connectionKeeper.get().start()
        // The answers the player gave about games are sent to the relay of the project (if they chose to share them).
        verdictSender.get().start()
        // And what the player says about the community ports.
        portVotes.get().start()
        // What the player says about the controls of a game goes the same way.
        controllerFeedbackSender.get().start()
        // And the runs where Valve's own Steam client did not connect.
        officialClientSender.get().start()
        reportSender.get().start()
        // What the players say about the games is read when GamePort starts (and when a page opens, if what is kept is old).
        compat.get().start()
        // What the developer's console says about the games (passthrough, launch arguments) is read when GamePort starts, and again when it comes back to the screen.
        gameDefaults.get().start()
        // The end of a game is also seen from the follow-up of the time played, for a game the system kills without it saying so.
        verdictAsker.get().start()
        // A game killed while GamePort was not looking (a minute or a day ago) is found out now.
        verdictAsker.get().checkRuns()
        // The games that may be missing their large files are asked whether they are, once Steam can be reached.
        expansionVerifier.get().start()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) {
                connectionKeeper.get().screenShown()
                verdictAsker.get().checkRuns()
                // Back in front: Steam is asked what changed in the library (new games, a game that got an Android build). At most once a minute.
                library.get().refreshLibrary(manual = false)
                gameDefaults.get().start()
                // The developer's requests to the player: asked for at most once every six hours, whatever the number of times GamePort comes back.
                playerRequests.get().checkIfDue()
            }
            override fun onActivityStopped(activity: android.app.Activity) {}
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) = connectionKeeper.get().screenOpened(activity.javaClass.name)
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) = connectionKeeper.get().screenClosed(activity.javaClass.name, activity.isFinishing)
        })
    }
}
