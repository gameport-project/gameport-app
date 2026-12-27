package app.gameport.core.model

/** What is known of the saves of a copy about to be removed. Only [HELD] lets it go without the player's word: what a copy kept in its own folders goes with it. */
enum class SavesProof {
    /** Steam holds every save this copy has. */
    HELD,

    /** No save was seen in the copy, whatever Steam has. That is a game never played as much as one that keeps its progress where GamePort does not look. */
    NONE_SEEN,

    /** The copy has saves Steam does not hold: refused by Steam, different on both sides, or in a place the sync does not cover. */
    NOT_HELD,

    /** Steam cannot be reached. */
    OFFLINE,

    /** The copy answered without looking at Steam: it is open, and was patched by a GamePort that did not ask for more. */
    NOT_LOOKED,

    /** The copy did not answer: a blocked game cannot, nor one patched before the question existed. */
    NO_ANSWER,
}

/**
 * What the player is asked before a copy goes whose saves are not known to be on Steam. [oldCopy]: the game is installed under its new name already, and the question is about the copy left behind.
 * [packageName]: the copy it is about. The answer holds for that one only: the game may have changed copies before it comes.
 */
data class SavesQuestion(val proof: SavesProof, val oldCopy: Boolean, val packageName: String)
