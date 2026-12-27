package app.gameport.core.install

import android.content.Context
import android.util.Log
import app.gameport.core.patch.GamePatcher
import app.gameport.core.settings.GameSettingsStore
import app.gameport.hook.CheckedCopy
import app.gameport.hook.OfficialClientBuild
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Valve's own Steam client, downloaded from Valve for the games whose player turned it on ([app.gameport.core.model.OfficialSteamClient]), and deleted when no game has it any more. GamePort does not carry it: only the
 * exact file it knows is kept and given to a game.
 */
@Singleton
class OfficialClientFiles @Inject constructor(
    @ApplicationContext private val context: Context,
    private val installed: InstalledGames,
    private val settings: GameSettingsStore,
    private val patcher: GamePatcher,
    private val auth: app.gameport.core.steam.SteamAuthRepository,
    private val gameDefaults: app.gameport.core.settings.GameDefaults,
) {
    enum class State { NONE, DOWNLOADING, READY, FAILED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root = File(context.noBackupFilesDir, "steam-client")
    private val library = File(File(root, OfficialClientBuild.SHA256.take(12)), OfficialClientBuild.LIBRARY)
    private val _state = MutableStateFlow(State.NONE)
    val state: StateFlow<State> = _state.asStateFlow()

    /** The build of the client in use, as a short fingerprint. */
    val build: String = OfficialClientBuild.SHA256.take(12)

    /** What Valve's server answered to the last download that failed (0: it did not answer, or gave another file). */
    @Volatile private var refusedWith = 0

    /** What a download came to for a game that did not find the client: null when it is there now, else what the server answered (0 when it did not). */
    suspend fun downloadFailure(): Int? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        settleNow()
        // Without the room for it, the failure is the device's.
        refusedWith.takeIf { _state.value == State.FAILED && context.noBackupFilesDir.usableSpace > OfficialClientBuild.SIZE * 2 }
    }

    /** Brings the client when a game wants it, removes it when none does. Called when GamePort starts and when the option of a game changes. */
    fun settle() {
        scope.launch { settleNow() }
    }

    @Synchronized
    private fun settleNow() {
        val chosen = installed.all().keys.filter(::agreed)
        if (chosen.isEmpty()) {
            root.deleteRecursively()
            _state.value = State.NONE
            return
        }
        if (chosen.none(::on)) {
            // Paused for all of them: nothing is downloaded, and what is there stays for when it is lifted.
            _state.value = if (library.length() == OfficialClientBuild.SIZE) State.READY else State.NONE
            return
        }
        _state.value = try {
            if (!CheckedCopy.`is`(library, OfficialClientBuild.SHA256, OfficialClientBuild.SIZE)) {
                // Also what an earlier version of GamePort kept.
                root.deleteRecursively()
                _state.value = State.DOWNLOADING
                download()
                Log.i(TAG, "Valve's Steam client is there")
            }
            State.READY
        } catch (e: Exception) {
            Log.w(TAG, "Valve's Steam client could not be downloaded", e)
            State.FAILED
        }
    }

    private fun download() {
        refusedWith = 0
        val connection = URL(OfficialClientBuild.URL).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                refusedWith = connection.responseCode
                throw IOException("the server answered ${connection.responseCode}")
            }
            connection.inputStream.use { unpack(it, library) }
        } finally {
            connection.disconnect()
        }
    }

    /** The client for a game that asks for the file of this fingerprint, or null: not one of GamePort's games, the option is off, not downloaded yet, or made for another build. */
    fun forGame(packageName: String, sha256: String): File? {
        if (sha256 != OfficialClientBuild.SHA256 || appIdFor(packageName) == null) return null
        // In place means whole and checked (see [CheckedCopy]), and the game checks its own copy again.
        if (library.length() == OfficialClientBuild.SIZE) return library
        if (_state.value != State.DOWNLOADING) settle()
        return null
    }

    private fun agreed(appId: Int) = app.gameport.core.model.OfficialSteamClient.allowed(settings.get(appId), auth.knownAccount)

    private fun on(appId: Int) = app.gameport.core.model.OfficialSteamClient.runs(settings.get(appId), auth.knownAccount, appId, gameDefaults.list)

    /** The app id of [packageName] when the official client is on for it (chosen by its player and not paused) and the game is one this GamePort patched, by the key it is signed with; null for anything else. */
    fun appIdFor(packageName: String): Int? {
        val appId = installed.all().entries.firstOrNull { it.value == packageName }?.key ?: return null
        return appId.takeIf { on(it) && patcher.signedHere(packageName) }
    }

    internal companion object {
        private const val TAG = "GPSteamClient"
        private const val TIMEOUT_MS = 20_000

        /** Takes the one library out of the archive Valve publishes. It is its first file: the rest is not even downloaded. */
        internal fun unpack(archive: InputStream, target: File, sha256: String = OfficialClientBuild.SHA256, size: Long = OfficialClientBuild.SIZE) {
            repeat(OfficialClientBuild.BEFORE_ZIP) { if (archive.read() < 0) throw IOException("the archive is empty") }
            val zip = ZipInputStream(archive)
            while (true) {
                val entry = zip.nextEntry ?: throw IOException("the library is not in the archive")
                if (entry.name == OfficialClientBuild.ENTRY) return CheckedCopy.write(zip, target, sha256, size)
            }
        }
    }
}
