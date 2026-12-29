package app.gameport.core.model

/** The last significant actions of GamePort (screens, games started, install steps), for its own crash log. Says nothing until [sink] is set. */
object AppTrail {
    @Volatile
    var sink: ((String) -> Unit)? = null

    /** Never throws: noting an action must not break it. */
    fun note(action: String) {
        runCatching { sink?.invoke(action) }
    }
}
