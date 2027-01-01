package app.gameport.core.model

/** The player's choice for one workaround: where the developer's list says so (automatic), always, or never. */
enum class WorkaroundMode { AUTO, ON, OFF;
    fun applies(listed: Boolean): Boolean = this == ON || (this == AUTO && listed)
}

/** How a workaround is told on a game's page: the words come from the developer's console, in the two languages. */
data class WorkaroundText(val nameEn: String, val nameFr: String, val textEn: String, val textFr: String) {
    fun name(french: Boolean): String = if (french) nameFr else nameEn
    fun text(french: Boolean): String = if (french) textFr else textEn
}

/**
 * The stand-in for Meta's OVRPlugin, as a workaround of the developer's list. It is put in the game by the patch, not asked of the layer, so it is not among [Workarounds.KNOWN]
 * and a change needs the game to be patched again.
 */
object OvrPluginStandIn {
    const val ID = "ovrplugin_stand_in"

    /** Whether [list] switches it on for [appId] on a device of [family] (`meta`, `pico`). */
    fun listed(list: GameDefaultsList, appId: Int, family: String?): Boolean = ID in list.workaroundsFor(appId, family)
}

/**
 * Valve's own Steam client run inside the game next to GamePort's stand-in, for the lobbies of Steam and its network only: the stand-in answers all the rest. It is not asked of the layer, so it is not among
 * [Workarounds.KNOWN]. The game is then handed the session of the Steam account. It is on for every game GamePort prepared for the signed-in account, unless the player turns it off for that game.
 */
object OfficialSteamClient {
    const val ID = "official_steam_client"

    val TEXT = WorkaroundText(
        nameEn = "Steam lobbies and network",
        nameFr = "Salons et réseau de Steam",
        textEn = "For online play through Steam's own lobbies. Valve's Steam client runs in the game for these, and GamePort keeps the rest. The game is given access to the Steam account. No password is given, but the game's code could use the Steam session in the name of this account. When the client fails, the game runs as with this option off.",
        textFr = "Pour le jeu en ligne par les salons de Steam. Le client Steam de Valve tourne dans le jeu pour cette partie, et GamePort garde le reste. Le jeu reçoit l'accès au compte Steam. Aucun mot de passe n'est donné, mais le code du jeu pourrait utiliser la session Steam au nom de ce compte. Quand le client échoue, le jeu fonctionne comme avec cette option désactivée.",
    )

    /**
     * Whether the game may have the session of [account]: the player did not turn it off, and [gameAccount], the account the game was prepared for, is the one that is signed in. A game of
     * someone who signed in before is never given the session of the account that signs in after.
     */
    fun allowed(settings: GameSettings, account: Long, gameAccount: Long): Boolean = settings.officialClient && account != 0L && gameAccount == account

    /** Why the game is not given the client now, or null when it is. The developer's pause and the setting aside after failures only take it away, and leave the choice as it is. */
    fun offBecause(settings: GameSettings, account: Long, gameAccount: Long, appId: Int, list: GameDefaultsList, setAside: Boolean = false): OfficialClientOff? = when {
        !settings.officialClient -> OfficialClientOff.TURNED_OFF
        !allowed(settings, account, gameAccount) -> OfficialClientOff.OTHER_ACCOUNT
        list.pausesOfficialClient(appId) -> OfficialClientOff.PAUSED
        setAside -> OfficialClientOff.SET_ASIDE
        else -> null
    }
}

/** Why a game is not given Valve's Steam client, in the words of a problem report. */
enum class OfficialClientOff(val words: String) {
    TURNED_OFF("turned off for this game"),
    OTHER_ACCOUNT("the game was not prepared for the account that is signed in"),
    PAUSED("paused from the console"),
    SET_ASIDE("set aside after runs that ended early or crashed in it"),
}

object Workarounds {
    /** What the injected layer of this version can do (xrlayer/workarounds.h): nothing else is shown or asked for. */
    val KNOWN = listOf("presence", "steam_frame_gpu", "steam_frame_identity", "steam_frame_maker", "steam_voice_call", "steam_voice_off")

    /** The ones a player can switch on or off on a game's page. The others only make a game work: they are never a setting, and nothing of them is shown. */
    val PLAYER_CHOICE = setOf("presence", "steam_frame_identity", "steam_frame_maker", "steam_voice_call", "steam_voice_off")

    /**
     * The words of a workaround the player can choose, for when the developer's console has none: the choice is always on the game's page, and the player has the last word.
     * The console's own words, when it has some, replace these.
     */
    val DEFAULT_TEXT = mapOf(
        "steam_frame_identity" to WorkaroundText(
            nameEn = "Steam Frame identity",
            nameFr = "Identité Steam Frame",
            textEn = "The game sees this device as a Steam Frame. For a game made for Steam that checks the Meta store on a Quest and refuses to start. Automatic turns it on for a game known or found to need it, and this choice can turn it on or off.",
            textFr = "Le jeu voit cet appareil comme un Steam Frame. Pour un jeu fait pour Steam qui vérifie le store Meta sur une Quest et refuse de démarrer. En automatique, activé pour un jeu connu ou détecté comme en ayant besoin, et ce choix permet de l'activer ou de le désactiver.",
        ),
        "steam_frame_maker" to WorkaroundText(
            nameEn = "Maker given as Valve",
            nameFr = "Constructeur annoncé comme Valve",
            textEn = "The game sees this device as made by Valve. For an Unreal game made for the Steam Frame that plays its sound with no image: it starts VR only on this maker. Automatic turns it on for a game known to need it. Applies at the next start of the game.",
            textFr = "Le jeu voit cet appareil comme fabriqué par Valve. Pour un jeu Unreal fait pour le Steam Frame qui joue le son sans image : il ne démarre la VR qu'avec ce constructeur. En automatique, activé pour un jeu connu comme en ayant besoin. S'applique au prochain lancement du jeu.",
        ),
        "steam_voice_call" to WorkaroundText(
            nameEn = "Steam microphone in call mode",
            nameFr = "Micro Steam en mode appel",
            textEn = "For a game whose voice chat goes through Steam: the microphone is recorded like a phone call, which removes the echo of the game's sound. To try when the other players hear an echo. Off unless the list or this choice turns it on. Applies at the next start of the game.",
            textFr = "Pour un jeu dont le vocal passe par Steam : le micro est enregistré comme un appel, ce qui retire l'écho du son du jeu. À essayer quand les autres joueurs entendent un écho. Désactivé sauf si la liste ou ce choix l'active. S'applique au prochain lancement du jeu.",
        ),
        "steam_voice_off" to WorkaroundText(
            nameEn = "Steam microphone turned off",
            nameFr = "Micro Steam coupé",
            textEn = "For a game whose voice chat goes through Steam and gets in the way of the sound: Steam leaves the microphone alone, and nothing said is sent through it. Off unless the list or this choice turns it on. Applies at the next start of the game.",
            textFr = "Pour un jeu dont le vocal passe par Steam et gêne le son : Steam ne touche plus au micro, et rien de ce qui est dit ne passe par lui. Désactivé sauf si la liste ou ce choix l'active. S'applique au prochain lancement du jeu.",
        ),
    )

    /**
     * What GamePort does by itself for a game, without the list and without anything for the player: Deadly Delivery (3743090) only signs in through Steam on a Steam Frame, Action Hero (4688290) only starts VR for a Valve device.
     */
    private val BUILT_IN = mapOf(3743090 to setOf("steam_frame_gpu"), 4688290 to setOf("steam_frame_maker"))

    /** What is built in for [appId]. */
    fun builtIn(appId: Int): Set<String> = BUILT_IN[appId].orEmpty()

    /**
     * The ids to ask the layer for, for [appId]: the player's choices, else what is built in or what the developer's list names ([listed]).
     * A built-in the player cannot choose is always on.
     */
    fun active(appId: Int, chosen: Map<String, WorkaroundMode>, listed: Set<String>): List<String> = KNOWN.filter { id ->
        val own = id in builtIn(appId)
        if (id in PLAYER_CHOICE) (chosen[id] ?: WorkaroundMode.AUTO).applies(own || id in listed) else own || id in listed
    }
}
