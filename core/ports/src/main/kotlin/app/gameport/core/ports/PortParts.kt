package app.gameport.core.ports

import app.gameport.core.catalog.Localized

/** The parts an install of a port is made of, and which of them are done: what the state alone, which only says what is going on now, does not tell. */
data class PortPlan(
    /** The app of the port is installed by this work. */
    val app: Boolean,
    val games: List<Game> = emptyList(),
    val appDone: Boolean = false,
    /** The game whose files the player brought, copied by this work: the copy is its part. */
    val copying: String? = null,
    /** The last thing that was going on, kept to tell which part a failure is about. */
    val last: PortInstallState? = null,
) {
    /** A game of Steam whose files are fetched. [missing]: it did not come, and the rest goes on without it. */
    data class Game(val sourceId: String, val name: Localized, val done: Boolean = false, val missing: Boolean = false)

    fun with(sourceId: String, name: Localized): PortPlan = if (games.any { it.sourceId == sourceId }) this else copy(games = games + Game(sourceId, name))

    fun done(sourceId: String): PortPlan = copy(games = games.map { if (it.sourceId == sourceId) it.copy(done = true, missing = false) else it })

    fun missing(sourceId: String): PortPlan = copy(games = games.map { if (it.sourceId == sourceId) it.copy(missing = true) else it })
}

/** Where one part stands. */
enum class PortStand { WAITING, ACTIVE, DONE, FAILED, MISSING }

/** One line under a port: its app, the files of one game, or their placement. */
sealed interface PortPart {
    val stand: PortStand

    data class App(override val stand: PortStand) : PortPart

    data class Game(val sourceId: String, val name: Localized, override val stand: PortStand) : PortPart

    /** The downloaded files being put where the port reads them. */
    data class Placing(override val stand: PortStand) : PortPart
}

private enum class Kind { APP, GAME, PLACING }

/** What the state is working on: the kind of part, and for a game which one. */
private fun PortPlan.target(state: PortInstallState?): Pair<Kind, String?>? = when (state) {
    PortInstallState.Resolving, is PortInstallState.Downloading, PortInstallState.Checking, is PortInstallState.Installing -> (Kind.APP to null).takeIf { app && !appDone }
    is PortInstallState.FetchingData -> Kind.GAME to state.sourceId
    is PortInstallState.CopyingData -> if (copying != null) Kind.GAME to copying else Kind.PLACING to null
    PortInstallState.PlacingData -> Kind.PLACING to null
    is PortInstallState.Failed, null -> null
}

/** The part a failure is about: said by the error when it can only be one, else the one that was being worked on. */
private fun PortPlan.failedTarget(failed: PortInstallState.Failed): Pair<Kind, String?>? {
    val working = target(last)
    fun game(): Pair<Kind, String?>? {
        val named = games.firstOrNull { it.name == failed.game }
        val at = named ?: games.firstOrNull { working?.first == Kind.GAME && it.sourceId == working.second } ?: games.firstOrNull { !it.done }
        return at?.let { Kind.GAME to it.sourceId }
    }
    return when (failed.error) {
        PortError.NO_RELEASE, PortError.TOO_MANY_REQUESTS, PortError.UNREADABLE, PortError.CORRUPT, PortError.WRONG_PACKAGE, PortError.WRONG_SIGNER,
        PortError.INSTALL_REFUSED, PortError.NOT_CONFIRMED,
        -> (Kind.APP to null).takeIf { app }
        PortError.NOT_SIGNED_IN, PortError.NOT_OWNED, PortError.NO_FILES, PortError.DATA_FAILED, PortError.GAME_INCOMPLETE,
        PortError.MANUAL_NOT_FOUND, PortError.MANUAL_INCOMPLETE, PortError.MANUAL_OVERLAP,
        -> game()
        else -> working
    }
}

/** The lines shown under a port: its app, then the games it needs, then their placement. */
fun portParts(plan: PortPlan, state: PortInstallState): List<PortPart> {
    val failed = (state as? PortInstallState.Failed)?.let(plan::failedTarget)
    val active = plan.target(state)
    fun stand(kind: Kind, id: String?, done: Boolean, missing: Boolean = false): PortStand = when {
        failed == kind to id -> PortStand.FAILED
        active == kind to id -> PortStand.ACTIVE
        missing -> PortStand.MISSING
        done -> PortStand.DONE
        else -> PortStand.WAITING
    }
    val parts = mutableListOf<PortPart>()
    if (plan.app) parts += PortPart.App(stand(Kind.APP, null, plan.appDone))
    plan.games.forEach { parts += PortPart.Game(it.sourceId, it.name, stand(Kind.GAME, it.sourceId, it.done, it.missing)) }
    val placing = active?.first == Kind.PLACING || failed?.first == Kind.PLACING
    // A copy of the player's files is its own placement.
    if (placing || (plan.games.isNotEmpty() && plan.copying == null)) parts += PortPart.Placing(stand(Kind.PLACING, null, false))
    return parts
}
