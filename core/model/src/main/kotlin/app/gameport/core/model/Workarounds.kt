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

object Workarounds {
    /** What the injected layer of this version can do (xrlayer/workarounds.h): nothing else is shown or asked for. */
    val KNOWN = listOf("presence", "steam_frame_gpu", "steam_frame_identity", "steam_voice_call", "steam_voice_off")

    /** The ones a player can switch on or off on a game's page. The others only make a game work: they are never a setting, and nothing of them is shown. */
    val PLAYER_CHOICE = setOf("presence", "steam_frame_identity", "steam_voice_call", "steam_voice_off")

    /**
     * The words of a workaround the player can choose, for when the developer's console has none: the choice is always on the game's page, off unless the list or the player says otherwise.
     * The console's own words, when it has some, replace these.
     */
    val DEFAULT_TEXT = mapOf(
        "steam_frame_identity" to WorkaroundText(
            nameEn = "Steam Frame identity",
            nameFr = "Identité Steam Frame",
            textEn = "The game sees this device as a Steam Frame. For a game made for Steam that checks the Meta store on a Quest and refuses to start. Off unless the list or this choice turns it on.",
            textFr = "Le jeu voit cet appareil comme un Steam Frame. Pour un jeu fait pour Steam qui vérifie le store Meta sur une Quest et refuse de démarrer. Désactivé sauf si la liste ou ce choix l'active.",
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
     * What GamePort does by itself for a game, without the list and without anything for the player: Deadly Delivery (3743090) only signs in through Steam on a Steam Frame.
     */
    private val BUILT_IN = mapOf(3743090 to setOf("steam_frame_gpu"))

    /** The ids to ask the layer for, for [appId]: what is built in, the player's choices, else what the developer's list names ([listed]). */
    fun active(appId: Int, chosen: Map<String, WorkaroundMode>, listed: Set<String>): List<String> = KNOWN.filter { id ->
        id in BUILT_IN[appId].orEmpty() || (chosen[id]?.takeIf { id in PLAYER_CHOICE } ?: WorkaroundMode.AUTO).applies(id in listed)
    }
}
