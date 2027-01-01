package app.gameport

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.gameport.core.designsystem.theme.GamePortTheme
import app.gameport.core.settings.AppLocale
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import app.gameport.core.settings.UserSettings
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settings: dagger.Lazy<UserSettings>

    @Inject lateinit var appUpdater: dagger.Lazy<app.gameport.core.install.AppUpdater>

    @Inject lateinit var logRetention: dagger.Lazy<app.gameport.core.sync.LogRetention>

    @Inject lateinit var device: dagger.Lazy<app.gameport.core.device.DeviceProfile>

    @Inject lateinit var achievements: dagger.Lazy<app.gameport.core.sync.AchievementNotifier>

    @Inject lateinit var alertStore: dagger.Lazy<app.gameport.core.settings.AndroidAlertStore>

    @Inject lateinit var installer: dagger.Lazy<app.gameport.core.install.GameInstallRepository>
    @Inject lateinit var ports: dagger.Lazy<app.gameport.core.ports.PortInstaller>

    /** The game whose Workshop page was asked for from outside (a game's "browse" button), until the screen has opened it. */
    private val workshopRequest = androidx.compose.runtime.mutableStateOf<Int?>(null)

    /** The mock-up of a game's page, asked for with `--ez mockup true` and only by a debug build. */
    private val mockupRequest = androidx.compose.runtime.mutableStateOf(false)

    private fun wantsMockup(intent: android.content.Intent?) =
        intent?.getBooleanExtra("mockup", false) == true && applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0

    private val notificationPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }

    /**
     * Android 13 and later show no notification until it is allowed, and GamePort's (a new Android version of a game, an achievement) would stay silent. The system's own window is shown
     * once per start, only when alerts are on and the device has not answered yet; the system stops showing it after two refusals.
     */
    private fun askForNotifications() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        lifecycleScope.launch {
            alertStore.get().display.first { it != app.gameport.core.model.AlertDisplay.OFF }
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                runCatching { notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    private val storagePermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }

    /**
     * Android 10 and earlier write a game's expansion files only with the storage permission: the system's window is shown once per start while it is not given. What
     * failed without it is put right when the answer comes back (see [onResume]).
     */
    private fun askForStorage() {
        if (!app.gameport.core.install.SharedStorageAccess.usesPermission() || app.gameport.core.install.SharedStorageAccess.granted(this)) return
        runCatching { storagePermission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) }
    }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLocale.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // GamePort keeps ending before its home screen: the crash screen takes its place, before anything of the app is built.
        if (app.gameport.core.sync.AppCrashLog.recovery) {
            startActivity(android.content.Intent(this, CrashRecoveryActivity::class.java))
            finish()
            return
        }
        app.gameport.core.sync.AppCrashLog.screenStarting()
        acknowledgeAchievement(intent)
        // A turn of the screen starts the activity again with the same intent: the page is not opened a second time.
        if (savedInstanceState == null) workshopRequest.value = workshopAppId(intent)
        // (Read every time: a phone turns the screen at start-up, which starts the activity again, and the page asked for must survive it.)
        mockupRequest.value = wantsMockup(intent)
        // Looks for a newer GamePort when the last look is old enough (and the player has not turned it off).
        appUpdater.get().checkIfDue()
        // Logs kept for problem reports: a week at most, and not for a game that was uninstalled.
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) { logRetention.get().run() }
        // The manifest starts every device in landscape, which is what a headset's panel needs (it cuts a portrait one off);
        // a phone or a tablet is then let turn as it is held.
        if (!device.get().isHeadset) requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        askForNotifications()
        // Not again when a turn of the screen starts the activity anew.
        if (savedInstanceState == null) askForStorage()
        enableEdgeToEdge()
        setContent {
            val display by settings.get().display.collectAsState()
            GamePortTheme(
                accent = Color(display.accent), gradientStart = Color(display.gradientStart), gradientEnd = Color(display.gradientEnd),
                glassTransparency = display.glassTransparency, artwork = display.backdrop, artworkStrength = display.backdropStrength, hoverAnimation = display.hoverAnimation,
            ) {
                GamePortApp(
                    openWorkshop = workshopRequest.value, onWorkshopOpened = { workshopRequest.value = null },
                    openMockup = mockupRequest.value, onMockupOpened = { mockupRequest.value = false },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The player is here to see Android's window: the copies that renamed installs left behind are removed now, not while nobody wears the headset.
        installer.get().removeLeftoverCopies()
        installer.get().repairAfterStorageAccess()
        ports.get().retryAfterStorageAccess()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        acknowledgeAchievement(intent)
        workshopAppId(intent)?.let { workshopRequest.value = it }
        if (wantsMockup(intent)) mockupRequest.value = true
    }

    /** GamePort was opened from the notification of an achievement: it is not brought back any more. */
    private fun acknowledgeAchievement(intent: android.content.Intent?) {
        intent?.getStringExtra(app.gameport.core.sync.AchievementNotifier.EXTRA_OPENED)?.let { achievements.get().opened(it) }
    }
}
