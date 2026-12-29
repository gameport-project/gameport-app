package app.gameport.core.steam

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What happened during the last sign-ins, step by step, in memory only: somebody who cannot sign in has no game to report about, and sends this instead. Facts only: never the account, the
 * password, a code, a token or an address.
 */
object SignInLog {
    private val lines = ArrayDeque<String>()
    private var active = false
    private val _failed = MutableStateFlow(false)

    private val _tries = MutableStateFlow(0)

    /** Counts the sign-ins: what was sent before the present one does not hold it. */
    val tries: StateFlow<Int> = _tries.asStateFlow()

    /** Something went wrong since the last sign-in that worked: there is something to send. */
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    @Synchronized
    fun begin(way: String) {
        active = true
        _tries.value++
        note("sign-in with $way")
    }

    /** Written only while a sign-in is on its way: the rest of the life of the connection has nothing to do here. */
    @Synchronized
    fun note(text: String) {
        if (!active) return
        Log.i(TAG, text)
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
        lines += "$time $text"
        while (lines.size > MAX_LINES) lines.removeFirst()
    }

    fun trouble() {
        _failed.value = true
    }

    @Synchronized
    fun end(result: String, success: Boolean = false) {
        note(result)
        active = false
        if (success) _failed.value = false
    }

    @Synchronized
    fun text(): String = lines.joinToString("\n")

    /** What Steam's library says of its connection. Of its other parts, only the kind of an error: their words could hold anything. */
    internal fun library(source: String, message: String?, error: Throwable?) {
        val kinds = generateSequence(error) { it.cause }.take(4).joinToString(" < ") { it.javaClass.simpleName }
        if (source == "WebSocketConnection") {
            if (message == null || QUIET.any(message::startsWith)) return
            note("connection: ${message.replace(HOST, " to a Steam server")} $kinds".trim())
        } else if (kinds.isNotEmpty()) {
            note("library, $source: $kinds")
        }
    }

    private val HOST = Regex(""" to \S+:\d+""")
    private val QUIET = listOf("Received", "Watchdog: No response for 15", "Watchdog: No response for 20", "Watchdog: No response for 25")
    private const val MAX_LINES = 400
    private const val TAG = "GPSignIn"
}
