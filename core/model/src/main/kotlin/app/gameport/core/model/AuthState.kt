package app.gameport.core.model

data class SteamAccount(
    val steamId: Long,
    val displayName: String,
)

sealed interface AuthState {
    /** Checking for a saved session at startup; the sign-in prompt must wait for the answer. */
    data object Connecting : AuthState

    data object SignedOut : AuthState

    /** The sign-in the player asked for is on its way to Steam, and can be cancelled. */
    data object SigningIn : AuthState

    data class AwaitingConfirmation(val challengeUrl: String) : AuthState

    /**
     * The account name and password were accepted and Steam waits for Steam Guard: the code of [kind] (null when the account has none to type), or, when [canApprove], an approval in
     * the Steam mobile app. [problem] says what became of the last try and [steamAnswer] is Steam's own name for it. [attempt] counts the codes sent, so that a second refusal is not taken for the first.
     */
    data class AwaitingCode(
        val kind: GuardCodeKind?,
        val emailHint: String?,
        val canApprove: Boolean = false,
        val problem: GuardProblem? = null,
        val steamAnswer: String? = null,
        val attempt: Int = 0,
        /** The request is over, and a new one can be asked for, to be approved: it is not made by itself, since it rings on the phone. */
        val canAskApproval: Boolean = false,
    ) : AuthState {
        /** An e-mail code that is too old, or that Steam did not answer: a new e-mail can be asked for. */
        val canAskEmail: Boolean get() = kind == GuardCodeKind.EMAIL && (problem == GuardProblem.EXPIRED_CODE || problem == GuardProblem.NO_ANSWER)

        /** Whether a code can be typed: an account may only have the approval. */
        val canType: Boolean get() = kind != null
    }

    /** [problem]: the known reasons, which the screen says in its own words. [reason] is Steam's own name for it, or the error as it came. */
    data class Failed(val reason: String?, val problem: SignInProblem? = null) : AuthState

    data class SignedIn(val account: SteamAccount) : AuthState
}

/** Where the Steam Guard code comes from: the Steam mobile app, or an e-mail sent by Steam. */
enum class GuardCodeKind { APP, EMAIL }

/** Why the Steam Guard code is asked for again. */
enum class GuardProblem {
    /** Steam says the code is not the right one. */
    WRONG_CODE,

    /** Steam says the code is too old. */
    EXPIRED_CODE,

    /** A new sign-in request was made (the last one had ended at Steam, or the player asked for it): it needs a new code. */
    NEW_REQUEST,

    /** Steam did not answer: the code was not checked. */
    NO_ANSWER,

    /** The approval in the mobile app can no longer be waited for (refused, or too late); a new one can be asked for, and a code still works when the account has one. */
    APPROVAL_OVER,

    /** The request had ended at Steam and a new one was made: it can be approved. */
    NEW_APPROVAL,

    /** The request had ended, and Steam did not answer when a new one was asked for. */
    APPROVAL_NO_ANSWER,

    /** Steam has not answered for a while and is being tried again by itself. */
    RECONNECTING,
}

/** Why a sign-in ended without success, when it is known. */
enum class SignInProblem {
    BAD_CREDENTIALS, TOO_MANY_ATTEMPTS, NO_CONNECTION, REQUEST_OVER,

    /** Steam accepted the code or the approval, then did not open the session. */
    NOT_FINISHED,

    /** The same, because it asks for an agreement to be accepted with the account. */
    AGREEMENT,
}

/** A Steam Guard code as Steam expects it: capitals and digits only, whatever the case, the spaces and the dashes it was typed with. */
fun steamGuardCode(typed: String): String = typed.filter(Char::isLetterOrDigit).map(Char::uppercaseChar).joinToString("")

/** Steam Guard codes have five characters; the spare codes of an account are longer, and are not cut. */
const val STEAM_GUARD_CODE_LENGTH = 5

/** How GamePort stands with Steam while someone is signed in. */
enum class SteamConnection {
    /** Connected. */
    ONLINE,

    /** Not connected, and trying again by itself. */
    CONNECTING,

    /** The player chose offline mode: GamePort stays off Steam. */
    OFFLINE_MODE,

    /** Not connected, and the attempts to reconnect ran out for now. */
    UNREACHABLE,
}
