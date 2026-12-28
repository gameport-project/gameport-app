package app.gameport.core.steam

import app.gameport.core.model.AuthState
import app.gameport.core.model.SteamConnection
import kotlinx.coroutines.flow.StateFlow

/** What Valve's own client needs to sign in inside a game. Never written down nor logged, hence no words of its own. */
class GameSession(val steamId: Long, val accountName: String, val token: String) {
    override fun toString() = "GameSession"
}

interface SteamAuthRepository {
    val authState: StateFlow<AuthState>

    /** The account of this device (its SteamID), known from the moment GamePort starts and before it reaches Steam; 0 when nobody is signed in. */
    val knownAccount: Long get() = (authState.value as? AuthState.SignedIn)?.account?.steamId ?: 0L

    /**
     * True while GamePort runs without a connection to Steam: by the player's choice (offline mode) or because
     * Steam could not be reached. The library and installed games still work from what was saved.
     */
    val offline: StateFlow<Boolean>

    /** Why and how: connected, reconnecting, offline by choice, or unreachable. */
    val connection: StateFlow<SteamConnection>

    /** Offline mode: stays off Steam until turned off. Turning it off reconnects. */
    suspend fun setOfflineMode(enabled: Boolean)

    /**
     * Connects again with the saved token on a new connection, to take a changed download region into account. A download in progress on the
     * old connection stops and can be resumed. Does nothing when not signed in or in offline mode.
     */
    suspend fun reconnect()

    /** Restores a previous session from the stored refresh token, if any. */
    suspend fun restoreSession()

    /**
     * GamePort is on screen again: connects at once, even when the session was taken by another GamePort or device a moment ago (the player is
     * here now, so this one has it).
     */
    suspend fun resume() = restoreSession()

    /**
     * Closes the connection to Steam without signing out: nothing needs it now. The next [restoreSession] (a game asking for its ticket, the
     * screen coming back) opens it again.
     */
    suspend fun release() {}

    /**
     * The session for Valve's own client inside a game whose player turned it on, and for nothing else. Null when signed out or offline, or when GamePort's own
     * connection would first have to be made again and [mayReconnect] says not to (a download is on it).
     */
    suspend fun sessionForGame(mayReconnect: Boolean): GameSession? = null

    /** From now on GamePort's connections take a number of their own, so that Valve's client in a game and GamePort do not close each other's. The present connection is left as it is. */
    fun leaveUsualLoginId() {}

    /** Starts a QR sign-in; returns when the flow succeeded, failed or was cancelled. */
    suspend fun beginQrSignIn()

    /** Starts a sign-in with the account name and password; Steam Guard is then answered with [submitGuardCode], or in the Steam mobile app. */
    suspend fun beginCredentialsSignIn(accountName: String, password: String)

    /** The Steam Guard code asked for by [app.gameport.core.model.AuthState.AwaitingCode]. */
    fun submitGuardCode(code: String)

    /** Asks Steam for a new e-mail with a code, or a new approval, when [app.gameport.core.model.AuthState.AwaitingCode] says one can be asked for. */
    fun requestGuardAgain()

    fun cancelSignIn()

    /** Leaves a failed sign-in, back to the choice of how to sign in. */
    fun resetSignIn()

    suspend fun signOut()
}
