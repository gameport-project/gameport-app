package app.gameport.core.model

/** Steam's results (EResult) by number, for what is decided without its library. */
object SteamResults {
    /** Steam could not answer right now: NoConnection, Busy, Timeout, ServiceUnavailable, TryAnotherCM. Nothing is wrong with what was asked. */
    val TRANSIENT = setOf(3, 10, 16, 20, 48)

    /** The account is in use somewhere else: LoggedInElsewhere, LogonSessionReplaced, AlreadyLoggedInElsewhere. */
    val SESSION_TAKEN = setOf(6, 34, 50)
}
