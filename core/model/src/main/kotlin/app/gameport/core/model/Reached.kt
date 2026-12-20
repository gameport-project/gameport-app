package app.gameport.core.model

/**
 * How far a game got, in the player's own experience, when the player says it did not work. One tap, a fixed list of codes: the report carries the code and nothing more
 * (`player.reached`), so it can be counted and read next to the files, which show how the game ran and not what was seen.
 */
enum class Reached(val code: String) {
    NEVER_STARTED("never_started"),
    MENU("menu"),
    IN_GAME("in_game"),
    OFFLINE_ONLY("offline_only"),
    OTHER("other"),
    ;

    companion object {
        /** The answer of [code], or null for a code this version does not know (a newer report read by an older one) or no answer. */
        fun parse(code: String?): Reached? = entries.firstOrNull { it.code == code }

        /** What a report writes: the code, or null when the question was not answered. */
        fun write(reached: Reached?): String? = reached?.code
    }
}
