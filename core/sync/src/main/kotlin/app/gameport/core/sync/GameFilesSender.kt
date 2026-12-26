package app.gameport.core.sync

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import app.gameport.core.device.DeviceProfile
import app.gameport.core.install.InstalledGames
import app.gameport.core.install.PackageGateway
import app.gameport.core.model.DiscordName
import app.gameport.core.model.Game
import app.gameport.core.model.GameFile
import app.gameport.core.model.GameFileChoice
import app.gameport.core.settings.GameDefaults
import app.gameport.core.settings.GameVerdicts
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject

/** Where the files of a game the player chose to send stand. */
sealed interface GameFilesState {
    data object Idle : GameFilesState

    /** On their way, from 0 to 1. */
    data class Sending(val fraction: Float) : GameFilesState

    /** It is over; [paths] are the files it was about, so the same ones can be sent again. */
    data class Done(val result: GameFilesResult, val paths: Set<String>) : GameFilesState
}

enum class GameFilesResult {
    /** The project has them. */
    SENT,

    /** No connection, or the relay is busy or full: trying again later can work. */
    LATER,

    /** They are more than the relay takes. */
    TOO_LARGE,

    /** The relay will not take them, or the files could not be read. */
    FAILED,
}

/** The files offered for a game, and the paths the developer asked for that were not sent yet. */
data class GameFilesOffer(val files: List<GameFile>, val wanted: Set<String>)

/** The relay did not take a part for good ([result] says what to tell). */
internal class GameFilesRefused(val result: GameFilesResult) : IOException(result.name)

/** What the relay opened for one sending. */
internal data class GameFilesUpload(val id: Int, val token: String, val partBytes: Int, val maxBytes: Long)

/** The three calls of the relay (see its README, "The files of a game"). */
internal class GameFilesRelay(
    private val address: String,
    /** How long to wait before each new try of a call that failed for a reason that may pass: about five minutes in all, so a lost network does not lose what already went. */
    private val waitsMs: List<Long> = listOf(2_000, 5_000, 10_000, 20_000, 30_000, 60_000, 60_000, 60_000, 60_000),
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    fun start(meta: ReportMeta, discord: String, files: List<GameFile>): GameFilesUpload {
        val body = buildJsonObject {
            putJsonArray("files") {
                files.forEach { file -> addJsonObject { put("name", file.path); put("size", file.size) } }
            }
        }.toString().toByteArray()
        val query = "appId=${meta.appId}&app=${urlEncode(meta.appVersion)}&device=${urlEncode(meta.device)}&voter=${urlEncode(meta.voter)}&discord=${urlEncode(discord)}"
        // Not tried again by itself: the player is there and sees that it did not start.
        val answer = call("$address/start?$query", null, body, body.size)
        if (answer.code != HttpURLConnection.HTTP_OK) throw GameFilesRefused(answer.refusal())
        val told = Json.parseToJsonElement(answer.text).jsonObject
        return GameFilesUpload(
            told.getValue("id").jsonPrimitive.int, told.getValue("token").jsonPrimitive.content,
            told.getValue("partBytes").jsonPrimitive.int.also { require(it in 1..MAX_PART_BYTES) }, told.getValue("maxBytes").jsonPrimitive.long,
        )
    }

    fun part(upload: GameFilesUpload, seq: Int, bytes: ByteArray, length: Int) = insist("$address/part?id=${upload.id}&seq=$seq", upload.token, bytes, length)

    fun finish(upload: GameFilesUpload, parts: Int) = insist("$address/finish?id=${upload.id}&parts=$parts", upload.token, ByteArray(0), 0)

    /** Makes a call until the relay takes it, refuses it for good, or the waits run out. Every one of these calls can be made twice without harm. */
    private fun insist(url: String, token: String, bytes: ByteArray, length: Int) {
        var tries = 0
        while (true) {
            val answer = runCatching { call(url, token, bytes, length) }.getOrElse { if (it is IOException) null else throw it }
            if (answer?.code == HttpURLConnection.HTTP_NO_CONTENT) return
            val refusal = answer?.refusal() ?: GameFilesResult.LATER
            if (refusal != GameFilesResult.LATER || tries >= waitsMs.size) throw GameFilesRefused(refusal)
            sleep(waitsMs[tries++])
        }
    }

    private class Answer(val code: Int, val text: String) {
        fun refusal() = when (code) {
            HttpURLConnection.HTTP_ENTITY_TOO_LARGE -> GameFilesResult.TOO_LARGE
            429, in 500..599 -> GameFilesResult.LATER
            else -> GameFilesResult.FAILED
        }
    }

    private fun call(url: String, token: String?, bytes: ByteArray, length: Int): Answer {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20_000
            connection.readTimeout = 90_000
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(length)
            connection.setRequestProperty("Content-Type", if (token == null) "application/json" else "application/octet-stream")
            token?.let { connection.setRequestProperty("x-gameport-upload", it) }
            connection.outputStream.use { it.write(bytes, 0, length) }
            val code = connection.responseCode
            Answer(code, if (code == HttpURLConnection.HTTP_OK) connection.inputStream.bufferedReader().use { it.readText() } else "")
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val MAX_PART_BYTES = 32 * 1024 * 1024
        private const val RELAY = "https://gameport-relay.gameport.workers.dev"

        fun addressFor(debuggable: Boolean) = if (debuggable) "$RELAY/test/files" else "$RELAY/files"
    }
}

/** What is written goes to the relay as it comes, a part at a time: a zip of hundreds of megabytes takes the memory of one part and no room on the device. */
internal class PartsOutput(private val relay: GameFilesRelay, private val upload: GameFilesUpload) : OutputStream() {
    private val part = ByteArray(upload.partBytes)
    private var filled = 0
    private var sent = 0
    private var total = 0L

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(b: ByteArray, off: Int, len: Int) {
        total += len
        if (total > upload.maxBytes) throw GameFilesRefused(GameFilesResult.TOO_LARGE)
        var at = off
        while (at < off + len) {
            val n = minOf(part.size - filled, off + len - at)
            b.copyInto(part, filled, at, at + n)
            filled += n
            at += n
            if (filled == part.size) flushPart()
        }
    }

    private fun flushPart() {
        if (Thread.interrupted()) throw InterruptedException()
        relay.part(upload, sent + 1, part, filled)
        sent++
        filled = 0
    }

    /** Sends what is left and has the relay put the zip together. Not in [close], which also runs after a failure. */
    fun finish() {
        if (filled > 0) flushPart()
        relay.finish(upload, sent)
    }
}

/**
 * Writes the chosen files in a zip, under files/, with a list (files.txt) that says what they are and what they come from. [open] gives the bytes of a file, [onProgress] follows them.
 */
internal fun writeGameFiles(out: OutputStream, header: String, files: List<GameFile>, open: (GameFile) -> java.io.InputStream, onProgress: (Float) -> Unit) {
    val total = files.sumOf { it.size }.coerceAtLeast(1)
    var done = 0L
    val listing = StringBuilder(header).append("\nThe files the player chose to send, in the files/ folder (path in the package, size, SHA-256):\n")
    val zip = ZipOutputStream(out)
    val buffer = ByteArray(64 * 1024)
    for (file in files) {
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        zip.putNextEntry(ZipEntry("files/" + file.path))
        open(file).use { input ->
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
                zip.write(buffer, 0, n)
                size += n
                done += n
                onProgress((done.toFloat() / total).coerceAtMost(1f))
            }
        }
        zip.closeEntry()
        listing.append("  ${file.path}  $size  ${digest.digest().joinToString("") { "%02x".format(it) }}\n")
    }
    zip.putNextEntry(ZipEntry("files.txt"))
    zip.write(listing.toString().toByteArray())
    zip.closeEntry()
    zip.finish()
}

/**
 * Sends files of an installed game to the project, for a player who chose them one by one in the window of the report. What can be chosen is decided by [GameFileChoice]. It goes on when the
 * window or the page is closed, as long as GamePort runs.
 */
@Singleton
class GameFilesSender @Inject constructor(
    @ApplicationContext private val context: Context,
    private val verdicts: GameVerdicts,
    private val device: DeviceProfile,
    private val packages: PackageGateway,
    private val installed: InstalledGames,
    private val defaults: GameDefaults,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val debuggable: Boolean get() = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val _states = MutableStateFlow<Map<Int, GameFilesState>>(emptyMap())

    /** Where the sending of each game stands (by its app id); a game that is not there has none. */
    val states: StateFlow<Map<Int, GameFilesState>> = _states.asStateFlow()

    private fun packageOf(game: Game): String? = installed.all()[game.appId]?.takeIf(packages::isInstalled)

    private fun scan(packageName: String): List<Pair<File, GameFile>> = packages.apkFilesOf(packageName).flatMap { apk ->
        runCatching {
            ZipFile(apk).use { zip ->
                zip.entries().asSequence().filter { !it.isDirectory && it.size >= 0 }.map { apk to GameFile(it.name, it.size, if (it.compressedSize >= 0) it.compressedSize else it.size) }.toList()
            }
        }.getOrDefault(emptyList())
    }

    /** The files already sent, for each game with the version they were from: the ones asked for are not ticked a second time. */
    private val alreadySent by lazy { context.getSharedPreferences("game-files-sent", Context.MODE_PRIVATE) }

    private fun versionOf(packageName: String): Long = runCatching { context.packageManager.getPackageInfo(packageName, 0).longVersionCode }.getOrDefault(0)

    private fun sentPaths(appId: Int, version: Long): Set<String> =
        alreadySent.getStringSet("$appId", null).orEmpty().filter { it.startsWith("$version|") }.map { it.substringAfter('|') }.toSet()

    /** What the player can choose from, or null when the game is not installed or holds nothing to offer. */
    suspend fun offer(game: Game): GameFilesOffer? = withContext(Dispatchers.IO) {
        val packageName = packageOf(game) ?: return@withContext null
        val wanted = defaults.list.wantedFiles[game.appId].orEmpty()
        val files = GameFileChoice.offered(scan(packageName).map { it.second }, wanted)
        if (files.isEmpty()) null else GameFilesOffer(files, GameFileChoice.ticked(files, wanted) - sentPaths(game.appId, versionOf(packageName)))
    }

    /** Starts sending the files at [paths], unless this game already has a sending under way. The Discord name must have been given. */
    fun send(game: Game, typedName: String, paths: Set<String>) {
        val name = DiscordName.clean(typedName)
        if (name.isEmpty() || paths.isEmpty()) return
        var mine = false
        _states.update { all ->
            mine = all[game.appId] !is GameFilesState.Sending
            if (mine) all + (game.appId to GameFilesState.Sending(0f)) else all
        }
        if (!mine) return
        scope.launch {
            val result = try {
                sendNow(game, name, paths)
                packageOf(game)?.let(::versionOf)?.let { version ->
                    alreadySent.edit().putStringSet("${game.appId}", (sentPaths(game.appId, version) + paths).map { "$version|$it" }.toSet()).apply()
                }
                GameFilesResult.SENT
            } catch (e: GameFilesRefused) {
                e.result
            } catch (e: IOException) {
                Log.w(TAG, "${game.appId}: the files did not go", e)
                GameFilesResult.LATER
            } catch (e: Exception) {
                Log.w(TAG, "${game.appId}: the files could not be sent", e)
                GameFilesResult.FAILED
            }
            Log.i(TAG, "${game.appId}: ${paths.size} files of the game: $result")
            _states.update { it + (game.appId to GameFilesState.Done(result, paths)) }
        }
    }

    /** The player has seen how it ended. */
    fun forget(appId: Int) = _states.update { if (it[appId] is GameFilesState.Done) it - appId else it }

    private fun sendNow(game: Game, name: String, paths: Set<String>) {
        val packageName = packageOf(game) ?: throw GameFilesRefused(GameFilesResult.FAILED)
        val found = scan(packageName)
        // Chosen again from what is offered: only a file the player could tick can go.
        val files = GameFileChoice.offered(found.map { it.second }).filter { it.path in paths }
        if (files.isEmpty()) throw GameFilesRefused(GameFilesResult.FAILED)
        if (GameFileChoice.tooLarge(files)) throw GameFilesRefused(GameFilesResult.TOO_LARGE)
        val appVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        val gameVersion = runCatching { context.packageManager.getPackageInfo(packageName, 0).let { "${it.versionName} (${it.longVersionCode})" } }.getOrDefault("unknown")
        val relay = GameFilesRelay(GameFilesRelay.addressFor(debuggable))
        val upload = relay.start(ReportMeta(game.appId, appVersion, device.kind, verdicts.voterId), name, files)
        val header = "Game: ${game.name} (${game.appId})\nPackage: $packageName\nGame version: $gameVersion\nGamePort: $appVersion\nDevice: ${android.os.Build.MODEL}\n"
        val parts = PartsOutput(relay, upload)
        writeGameFiles(parts, header, files, open = { file ->
            val zip = ZipFile(found.first { it.second.path == file.path }.first)
            object : java.io.FilterInputStream(zip.getInputStream(zip.getEntry(file.path))) {
                override fun close() = zip.use { super.close() }
            }
        }) { fraction -> _states.update { it + (game.appId to GameFilesState.Sending(fraction)) } }
        parts.finish()
    }

    private companion object {
        const val TAG = "GPGameFiles"
    }
}
