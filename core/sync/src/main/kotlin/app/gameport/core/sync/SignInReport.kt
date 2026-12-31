package app.gameport.core.sync

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import app.gameport.core.device.DeviceProfile
import app.gameport.core.settings.GameVerdicts
import app.gameport.core.steam.SignInLog
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What became of the details of a sign-in that failed. */
sealed interface SignInReportResult {
    data object Sent : SignInReportResult

    /** They could not be sent: they are in the Downloads of the device, to be given by hand. */
    data class Saved(val fileName: String) : SignInReportResult
    data object Failed : SignInReportResult
}

/** The Steam application of the relay's reports that are about no game: Steam itself. */
internal const val SIGN_IN_APP_ID = 753

/**
 * The details of a sign-in that failed, for somebody who has no game page to report from. They go the way of the other reports, which asks for no account, only when the player presses the
 * button. They hold the steps ([SignInLog]), the device, its language and clock, the kind of network and its settings, and the version of GamePort: nothing of the Steam account. The random
 * number of the installation goes with them, as with every report: the project can link it to the Discord name the player may have given with an earlier one. The page says all of it.
 */
@Singleton
class SignInReport @Inject constructor(
    @ApplicationContext private val context: Context,
    private val verdicts: GameVerdicts,
    private val device: DeviceProfile,
) {
    suspend fun send(): SignInReportResult = withContext(Dispatchers.IO) {
        val zip = runCatching { signInZip(SignInLog.text(), facts()) }.getOrNull() ?: return@withContext SignInReportResult.Failed
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val delivery = HttpReportTransport(HttpReportTransport.addressFor(debuggable)).post(ReportMeta(SIGN_IN_APP_ID, appVersion(), device.kind, verdicts.voterId), zip) {}
        Log.i("GPReport", "the details of the sign-in: $delivery")
        if (delivery == Delivery.SENT) return@withContext SignInReportResult.Sent
        val name = "gameport-sign-in-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.zip"
        if (context.saveZipToDownloads(name) { it.write(zip) } != null) SignInReportResult.Saved(name) else SignInReportResult.Failed
    }

    private fun appVersion() = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    private fun facts(): String = buildString {
        appendLine("GamePort: ${appVersion()}")
        appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${systemLabelOf(device)}")
        appendLine("language: ${Locale.getDefault().language}")
        // Next to the time the report arrives: a clock that is wrong is one cause of a sign-in that fails.
        appendLine("time of the device (UTC): ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())}")
        appendLine("time set by the network: ${runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME) == 1 }.getOrNull() ?: "unknown"}")
        appendLine("GamePort started ${(SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()) / 1_000} s ago")
        append(runCatching { network() }.getOrDefault("network: unknown"))
    }

    /** The kind of network, never its name or an address. */
    private fun network(): String {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val active = manager.activeNetwork ?: return "network: none"
        val can = manager.getNetworkCapabilities(active) ?: return "network: unknown"
        val kinds = listOf(
            NetworkCapabilities.TRANSPORT_WIFI to "Wi-Fi", NetworkCapabilities.TRANSPORT_CELLULAR to "mobile", NetworkCapabilities.TRANSPORT_ETHERNET to "cable",
            NetworkCapabilities.TRANSPORT_BLUETOOTH to "Bluetooth", NetworkCapabilities.TRANSPORT_VPN to "VPN",
        ).filter { can.hasTransport(it.first) }.joinToString("+") { it.second }
        val link = manager.getLinkProperties(active)
        return "network: ${kinds.ifEmpty { "other" }}, reaches the internet: ${can.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)}, " +
            "asks for a page first: ${can.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)}, private DNS: ${link?.isPrivateDnsActive}, proxy: ${link?.httpProxy != null}"
    }
}

/** The zip of the details: one text, cleaned once more as the text of a game is, although nothing personal is written in it. */
internal fun signInZip(steps: String, facts: String): ByteArray = ByteArrayOutputStream().also { out ->
    ZipOutputStream(out).use { it.textEntry("sign-in.txt", facts + "\n\n" + ReportRedactor.clean(steps, strict = true) + "\n") }
}.toByteArray()
