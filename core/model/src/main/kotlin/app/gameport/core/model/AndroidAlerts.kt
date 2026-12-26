package app.gameport.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** How the alerts about new Android games show: the bell alone (the default), the bell and a card on the home, or nothing. */
enum class AlertDisplay(val id: String) {
    BELL("bell"),
    BELL_AND_CARD("bell_card"),
    OFF("off"),
    ;

    companion object {
        fun of(id: String?): AlertDisplay = entries.firstOrNull { it.id == id } ?: BELL
    }
}

/** A game the player owns or wishes for, which now has an Android version: why it is told ([wishlist], [library]) and when it was found. */
@Serializable
data class AndroidAlert(val appId: Int, val wishlist: Boolean, val library: Boolean, val foundAt: Long, val read: Boolean = false)

/**
 * The alerts about games that get an Android version, as plain data so the rules are tested without a device. The question is asked once, when an app is new in the catalog: does the
 * account own it, or wish for it, already? If so it is an alert. If not it is settled for good, so that buying a game, or wishing for it, long after it got its Android version says nothing.
 *
 * [known] are the apps that are settled: the first look only learns them (a whole catalog is not news). An app that is new and in neither list is in [maybe] until it is looked at once
 * more, because a library read in part (still being scanned) would make it look unwanted for good, and [seenAt] is when the library was first read without it: after [GRACE_MS] it is
 * settled whatever the lists say. [rules] tells a book written before that was so.
 */
@Serializable
data class AlertBook(
    val known: Set<Int> = emptySet(),
    val alerts: List<AndroidAlert> = emptyList(),
    val maybe: Set<Int> = emptySet(),
    val seenAt: Map<Int, Long> = emptyMap(),
    val rules: Int = 1,
) {
    val unread: List<AndroidAlert> get() = alerts.filter { !it.read }

    /**
     * Looks at the catalog again. [android] is every app the catalog lists, [owned] the apps of the account and [wished] its wishlist, each null when it could not be read. The library
     * alone is enough to settle an app as unwanted: a wishlist that is empty or private reads as missing, and waiting for it would leave every app new for ever.
     */
    fun checked(android: Set<Int>, owned: Set<Int>?, wished: Set<Int>?, now: Long): AlertBook {
        if (android.isEmpty()) return this
        if (known.isEmpty()) return copy(known = android, rules = RULES)
        if (rules < RULES && owned != null) {
            // A book from before: apps that got their Android version long ago are still "new" in it, and would be told the day they are bought.
            val stuck = (android - known).filterTo(HashSet()) { it !in owned && wished?.contains(it) != true }
            return copy(known = known + stuck, maybe = maybe - stuck, rules = RULES).checked(android, owned, wished, now)
        }
        val told = alerts.mapTo(HashSet()) { it.appId }
        val found = ArrayList<AndroidAlert>()
        val decided = HashSet<Int>()
        val doubtful = HashSet<Int>()
        val seen = HashMap(seenAt)
        for (appId in android - known) {
            val inLibrary = owned?.contains(appId)
            val onWishlist = wished?.contains(appId)
            val yes = inLibrary == true || onWishlist == true
            val since = seenAt[appId]
            val late = since != null && now - since > GRACE_MS
            when {
                late -> if (owned != null) decided += appId
                yes -> {
                    if (appId !in told) found += AndroidAlert(appId, wishlist = onWishlist == true, library = inLibrary == true, foundAt = now)
                    decided += appId
                }
                owned != null -> {
                    seen.getOrPut(appId) { now }
                    if (wished != null && appId in maybe) decided += appId else doubtful += appId
                }
            }
        }
        return copy(
            known = known + decided,
            alerts = (alerts + found).takeLast(MAX_ALERTS),
            maybe = (maybe + doubtful - decided).intersect(android),
            seenAt = seen.filterKeys { it in android && it !in decided },
        )
    }

    /**
     * The apps [gone] had an Android version and are withdrawn for now: they are settled, so one that comes back is not told as a game that gets its Android version. A book that is empty
     * is left so: its first look learns the catalog.
     */
    fun settled(gone: Set<Int>): AlertBook = if (known.isEmpty() || known.containsAll(gone)) this else copy(known = known + gone, maybe = maybe - gone, seenAt = seenAt - gone)

    /** The player looked at the alert of this game. */
    fun read(appId: Int): AlertBook = copy(alerts = alerts.map { if (it.appId == appId) it.copy(read = true) else it })

    fun readAll(): AlertBook = copy(alerts = alerts.map { it.copy(read = true) })

    /** The alert is taken off the list (the player has the game, or no longer wants to hear of it). */
    fun dismissed(appId: Int): AlertBook = copy(alerts = alerts.filter { it.appId != appId })

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        /** The rules this code settles the apps with: a book with less was written by an older one. */
        const val RULES = 2

        /** How long an app that is new in the catalog can still turn out to be one the account already had: the time for a library read in part to be read whole. */
        const val GRACE_MS = 24L * 60 * 60 * 1000

        /** The oldest alerts go first: a list that was never looked at does not grow for ever. */
        const val MAX_ALERTS = 50

        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(text: String?): AlertBook = runCatching { json.decodeFromString(serializer(), text.orEmpty()) }.getOrDefault(AlertBook())
    }
}
