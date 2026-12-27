package app.gameport.core.model

/**
 * Who carries the disguise for the store of the device: a name of GamePort's own ([RenamedPackages]), GamePort in the name of the game and its logo on the icon.
 *
 * Three things decide it, kept apart so that none is mistaken for another:
 * - the player's choice for one game ([GameSettings.picoDisguise]), which always wins; automatic is the absence of a choice;
 * - the general setting, looked at only when a game that is not on the device is installed, or when the player asks for the installed ones to be moved;
 * - what the general setting gave a game, written down for that game ("given"): it is what keeps the disguise at the later patches and updates, whatever the general
 *   setting has become since.
 */
object StoreDisguise {
    /** The choice written in the settings: only a yes was ever written before "never" could be told from "not chosen", so nothing written is no choice. */
    fun choiceOf(stored: Boolean?): WorkaroundMode = when (stored) {
        true -> WorkaroundMode.ON
        false -> WorkaroundMode.OFF
        null -> WorkaroundMode.AUTO
    }

    /** What is written for a choice; null writes nothing. */
    fun storedOf(choice: WorkaroundMode): Boolean? = when (choice) {
        WorkaroundMode.ON -> true
        WorkaroundMode.OFF -> false
        WorkaroundMode.AUTO -> null
    }

    /** The player said no for this game: to the disguise, or to the name of GamePort's own that is a part of it. */
    fun refused(settings: GameSettings): Boolean = settings.picoDisguise == WorkaroundMode.OFF || settings.packageName == PackageNameMode.OFF

    /**
     * Whether the general setting gives the disguise to a game being installed. [there]: the game is on the device already, complete or not, so this is an update, a repair or a
     * patch, which never move it. [isVr] is null when it is not known: only a game known to be flat is left out, as it has no page of compatibility options.
     */
    fun givenAtInstall(available: Boolean, always: Boolean, settings: GameSettings, there: Boolean, isVr: Boolean?): Boolean =
        available && always && !there && isVr != false && !refused(settings)

    /**
     * Whether what the general setting gave the game holds now. A game on the device ([installedAs]) under another name than GamePort's own was never moved: what was written
     * down for it is not acted on, so no later patch moves it by itself.
     */
    fun givenHolds(given: Boolean, settings: GameSettings, installedAs: String?): Boolean =
        given && !refused(settings) && (installedAs == null || RenamedPackages.isOurs(installedAs))

    /** Whether the game carries the disguise at its next patch: the player's choice first, then what the general setting gave it. */
    fun inForce(available: Boolean, given: Boolean, settings: GameSettings, installedAs: String?): Boolean =
        available && (settings.picoDisguise == WorkaroundMode.ON || givenHolds(given, settings, installedAs))

    /**
     * The settings of a game whose move to another name was given up, so that no later patch moves it: automatic leaves an installed game under the name it has. [renamed]: the copy
     * on the device carries a name of GamePort's own. [worn]: it has GamePort in its name or on its icon, which it keeps: under its own name that is the disguise and no move.
     */
    fun leftAsItIs(settings: GameSettings, renamed: Boolean, worn: Boolean): GameSettings = when {
        renamed -> settings.copy(packageName = PackageNameMode.ON)
        worn && settings.picoDisguise == WorkaroundMode.ON -> settings.copy(packageName = PackageNameMode.OFF)
        else -> settings.copy(
            packageName = if (settings.packageName == PackageNameMode.ON) PackageNameMode.AUTO else settings.packageName,
            picoDisguise = if (settings.picoDisguise == WorkaroundMode.ON) WorkaroundMode.AUTO else settings.picoDisguise,
        )
    }

    /**
     * Whether an installed game is one of those the player may ask to move, all at once. [worn]: the copy on the device already has all of it. [patched]: it carries the
     * patch of this GamePort, without which its saves cannot be sent first.
     */
    fun movable(available: Boolean, settings: GameSettings, worn: Boolean, patched: Boolean, isVr: Boolean?): Boolean =
        available && !worn && patched && isVr != false && !refused(settings)
}

/** What the page of a game tells of the disguise. [byGeneral]: the general setting gave it, not a choice for this game. [keptOff]: the game stays without it although the general setting is on. */
data class DisguiseState(val on: Boolean = false, val byGeneral: Boolean = false, val keptOff: Boolean = false)
