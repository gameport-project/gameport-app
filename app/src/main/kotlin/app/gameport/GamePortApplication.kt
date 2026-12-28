package app.gameport

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class GamePortApplication : Application() {
    @Inject lateinit var achievements: app.gameport.core.sync.AchievementNotifier
    @Inject lateinit var steamAchievements: app.gameport.core.sync.SteamAchievementSync
    @Inject lateinit var steamScores: app.gameport.core.sync.SteamScoreSync
    @Inject lateinit var officialClient: app.gameport.core.install.OfficialClientFiles
    @Inject lateinit var officialClientSender: app.gameport.core.sync.OfficialClientSender
    @Inject lateinit var saveCatchUp: app.gameport.core.sync.SaveCatchUp
    @Inject lateinit var connectionKeeper: app.gameport.core.sync.ConnectionKeeper
    @Inject lateinit var verdictSender: app.gameport.core.sync.VerdictSender
    @Inject lateinit var controllerFeedbackSender: app.gameport.core.sync.ControllerFeedbackSender
    @Inject lateinit var reportSender: app.gameport.core.sync.ReportSender
    @Inject lateinit var compat: app.gameport.core.sync.CompatRepository
    @Inject lateinit var gameDefaults: app.gameport.core.settings.GameDefaults
    @Inject lateinit var verdictAsker: app.gameport.core.sync.VerdictAsker
    @Inject lateinit var expansionVerifier: app.gameport.core.sync.ExpansionVerifier
    @Inject lateinit var playerRequests: app.gameport.core.sync.PlayerRequestsRepository
    @Inject lateinit var library: app.gameport.core.steam.SteamLibraryRepository

    override fun onCreate() {
        super.onCreate()
        // A headset stops GamePort when a game is left, which removes its notifications: the achievements not yet removed come back.
        achievements.restore()
        // Achievements waiting to be added to the Steam account are sent as soon as Steam can be reached.
        steamAchievements.start()
        // The same goes for the scores of the leaderboards.
        steamScores.start()
        officialClient.settle()
        // Saves of a game played without a connection are sent once Steam can be reached again.
        saveCatchUp.start()
        // Quitting GamePort closes its connection to Steam too (see [ConnectionKeeper]).
        connectionKeeper.start()
        // The answers the player gave about games are sent to the relay of the project (if they chose to share them).
        verdictSender.start()
        // What the player says about the controls of a game goes the same way.
        controllerFeedbackSender.start()
        // And the runs where Valve's own Steam client, chosen by the player, did not connect.
        officialClientSender.start()
        reportSender.start()
        // What the players say about the games is read when GamePort starts (and when a page opens, if what is kept is old).
        compat.start()
        // What the developer's console says about the games (passthrough, launch arguments) is read when GamePort starts, and again when it comes back to the screen.
        gameDefaults.start()
        // The end of a game is also seen from the follow-up of the time played, for a game the system kills without it saying so.
        verdictAsker.start()
        // A game killed while GamePort was not looking (a minute or a day ago) is found out now.
        verdictAsker.checkRuns()
        // The games that may be missing their large files are asked whether they are, once Steam can be reached.
        expansionVerifier.start()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) {
                connectionKeeper.screenShown()
                verdictAsker.checkRuns()
                // Back in front: Steam is asked what changed in the library (new games, a game that got an Android build). At most once a minute.
                library.refreshLibrary(manual = false)
                gameDefaults.start()
                // The developer's requests to the player: asked for at most once every six hours, whatever the number of times GamePort comes back.
                playerRequests.checkIfDue()
            }
            override fun onActivityStopped(activity: android.app.Activity) {}
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) = connectionKeeper.screenOpened(activity.javaClass.name)
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) = connectionKeeper.screenClosed(activity.javaClass.name, activity.isFinishing)
        })
    }
}
