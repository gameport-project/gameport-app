package app.gameport.core.sync

/** The copy a sync is about: the one recorded for its game, or one [leftBehind] under its other name. */
internal data class AskedCopy(val appId: Int, val leftBehind: Boolean)

/**
 * Which copy a game that starts a sync is, or null when it is not to be synced. [recorded] is the game recorded under its package, [askedFor] the one GamePort asks the copy about.
 * A copy left behind is only looked at when GamePort asks for its saves, before it is removed ([catchUp]): played, it is a game GamePort does not know, as before.
 */
internal fun askedCopy(recorded: Int?, askedFor: Int?, launch: Boolean, catchUp: Boolean): AskedCopy? = when {
    recorded != null -> AskedCopy(recorded, leftBehind = false)
    askedFor != null && catchUp && !launch -> AskedCopy(askedFor, leftBehind = true)
    else -> null
}

/** What GamePort keeps of the saves of a game: what the pages show, what is still to send, and what both sides last agreed on. */
internal interface SyncRecords {
    fun status(status: SyncStatus)

    fun local(files: List<SnapFile>)

    fun cloud(pass: SavePass, files: List<SnapFile>)

    fun agreed(accountId: Long, pass: SavePass): Baseline?

    fun agree(accountId: Long, pass: SavePass, baseline: Baseline)

    /** The player's choice waiting on the page of the saves, as this look follows it (see [choiceOf]); null when there is none. [asked]: GamePort asked before it removes the copy. */
    fun waitingChoice(asked: Boolean): Side?

    /** [side], the waiting choice a look followed, has come true: it is used up. */
    fun applied(side: Side)

    /** False when a conflict is not put to the player. */
    val asksPlayer: Boolean
}

/** The records of a copy left behind: what is kept of the game is about its other copy, so nothing is written, and only what this copy last had on Steam is read. */
internal class LeftCopyRecords(private val pending: () -> Side?, private val lastHeld: (accountId: Long) -> Baseline?) : SyncRecords {
    override fun status(status: SyncStatus) = Unit

    override fun local(files: List<SnapFile>) = Unit

    override fun cloud(pass: SavePass, files: List<SnapFile>) = Unit

    override fun agreed(accountId: Long, pass: SavePass): Baseline? = lastHeld(accountId)

    override fun agree(accountId: Long, pass: SavePass, baseline: Baseline) = Unit

    /** The choice is about the game, and is its next start's: a copy left behind only sends nothing over it. */
    override fun waitingChoice(asked: Boolean): Side? = choiceOf(asked = true, peek = pending)

    override fun applied(side: Side) = Unit

    override val asksPlayer = false
}

internal class GameRecords(
    private val appId: Int,
    private val statuses: SyncStatusStore,
    private val snapshots: SaveSnapshotStore,
    private val baselines: BaselineStore,
    private val pending: PendingSyncStore,
) : SyncRecords {
    override fun status(status: SyncStatus) = statuses.record(appId, status)

    override fun local(files: List<SnapFile>) = snapshots.saveLocal(appId, files)

    /** The page of the saves shows the Android saves, or the Windows copy while a pass reads that. */
    override fun cloud(pass: SavePass, files: List<SnapFile>) = if (pass.isPc) snapshots.savePc(appId, files) else snapshots.saveCloud(appId, files)

    override fun agreed(accountId: Long, pass: SavePass): Baseline? = baselines.load(accountId, key(pass))

    override fun agree(accountId: Long, pass: SavePass, baseline: Baseline) = baselines.save(accountId, key(pass), baseline)

    override fun waitingChoice(asked: Boolean): Side? = choiceOf(asked, peek = { pending.peek(appId) })

    override fun applied(side: Side) {
        // Another one made meanwhile on the page stays.
        if (pending.peek(appId) == side) pending.clear(appId)
    }

    override val asksPlayer = true

    /** The Windows saves have a record of their own: what was agreed with them says nothing about the Android saves, and the other way round. */
    private fun key(pass: SavePass) = if (pass.isPc) -appId else appId
}

/**
 * The player's waiting choice as a look follows it. A look never uses it up: it stays until it has come true (see [SyncRecords.applied]), so a sync that is cut and made again follows the
 * same side. The look GamePort asks for before it removes a copy ([asked]) only follows Steam's saves, when they were chosen, and has nothing sent over them.
 */
internal fun choiceOf(asked: Boolean, peek: () -> Side?): Side? = peek().takeIf { !asked || it == Side.CLOUD }

/** The records a sync writes: the game's own, or the ones of a copy left behind, which touch nothing of the game's. */
internal fun recordsOf(copy: AskedCopy, game: (appId: Int) -> SyncRecords, left: () -> SyncRecords): SyncRecords = if (copy.leftBehind) left() else game(copy.appId)
