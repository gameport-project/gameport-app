package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidAlertsTest {
    private val start = AlertBook().checked(setOf(1, 2), owned = setOf(1), wished = setOf(2), now = 10)

    @Test
    fun theFirstLookOnlyLearnsTheCatalog() {
        assertEquals(setOf(1, 2), start.known)
        assertTrue(start.alerts.isEmpty())
    }

    @Test
    fun aNewAppOfTheWishlistOrTheLibraryIsAnAlertWithItsReason() {
        val book = start.checked(setOf(1, 2, 3, 4, 5), owned = setOf(3, 5), wished = setOf(4, 5), now = 20)
        assertEquals(listOf(3, 4, 5), book.alerts.map { it.appId })
        assertEquals(listOf(true to false, false to true, true to true), book.alerts.map { it.library to it.wishlist })
        assertEquals(setOf(1, 2, 3, 4, 5), book.known)
    }

    @Test
    fun aNewAppThatNobodyWantsIsForgottenOnlyAtTheSecondLookWithoutAnAlert() {
        val first = start.checked(setOf(1, 2, 9), owned = setOf(1), wished = setOf(2), now = 20)
        assertTrue(first.alerts.isEmpty())
        assertTrue(9 !in first.known)
        val second = first.checked(setOf(1, 2, 9), owned = setOf(1), wished = setOf(2), now = 30)
        assertTrue(second.alerts.isEmpty())
        assertTrue(9 in second.known)
        assertTrue(9 !in second.maybe)
    }

    @Test
    fun aLibraryReadInPartDoesNotLoseTheAlertOfAGameItMissedAtFirst() {
        val partial = start.checked(setOf(1, 2, 6), owned = setOf(1), wished = setOf(2), now = 20)
        val whole = partial.checked(setOf(1, 2, 6), owned = setOf(1, 6), wished = setOf(2), now = 30)
        assertEquals(listOf(6), whole.alerts.map { it.appId })
    }

    @Test
    fun withNeitherListReadNothingIsDecided() {
        val book = start.checked(setOf(1, 2, 5), owned = null, wished = null, now = 20)
        assertEquals(start, book)
    }

    @Test
    fun aDismissedAlertIsNotMadeAgainByTheSameCatalog() {
        val alerted = start.checked(setOf(1, 2, 3), owned = setOf(3), wished = emptySet(), now = 20)
        val again = alerted.dismissed(3).checked(setOf(1, 2, 3), owned = setOf(3), wished = emptySet(), now = 40)
        assertTrue(again.alerts.isEmpty())
    }

    @Test
    fun anAppThatCannotBeToldBecauseAListIsMissingIsLookedAtAgain() {
        val unknown = start.checked(setOf(1, 2, 7), owned = setOf(1), wished = null, now = 20)
        assertTrue(unknown.alerts.isEmpty())
        assertTrue(7 !in unknown.known)
        // The wishlist comes back with it: the alert is made then.
        val later = unknown.checked(setOf(1, 2, 7), owned = setOf(1), wished = setOf(7), now = 30)
        assertEquals(listOf(7), later.alerts.map { it.appId })
        assertTrue(7 in later.known)
    }

    @Test
    fun anAppOfTheLibraryIsAnAlertEvenWhenTheWishlistIsMissing() {
        val book = start.checked(setOf(1, 2, 8), owned = setOf(8), wished = null, now = 20)
        assertEquals(listOf(8), book.alerts.map { it.appId })
    }

    @Test
    fun anEmptyCatalogChangesNothingAndTheSameAppIsNeverToldTwice() {
        assertEquals(start, start.checked(emptySet(), setOf(1), setOf(2), 20))
        val once = start.checked(setOf(1, 2, 3), setOf(3), emptySet(), 20)
        val again = once.copy(known = start.known).checked(setOf(1, 2, 3), setOf(3), emptySet(), 40)
        assertEquals(1, again.alerts.size)
    }

    @Test
    fun readingDismissingAndCountingUnread() {
        val book = start.checked(setOf(1, 2, 3, 4), owned = setOf(3, 4), wished = emptySet(), now = 20)
        assertEquals(2, book.unread.size)
        val one = book.read(3)
        assertEquals(listOf(4), one.unread.map { it.appId })
        assertEquals(0, one.readAll().unread.size)
        assertEquals(listOf(3), book.dismissed(4).alerts.map { it.appId })
    }

    @Test
    fun theListKeepsTheLatestAlertsOnly() {
        val many = (100..160).toSet()
        val book = start.checked(start.known + many, owned = many, wished = emptySet(), now = 20)
        assertEquals(AlertBook.MAX_ALERTS, book.alerts.size)
        assertEquals(160, book.alerts.last().appId)
    }

    @Test
    fun theBookIsWrittenAndReadBackAndABrokenTextGivesAnEmptyBook() {
        val book = start.checked(setOf(1, 2, 3), owned = setOf(3), wished = emptySet(), now = 20)
        assertEquals(book, AlertBook.fromJson(book.toJson()))
        assertEquals(AlertBook(), AlertBook.fromJson("not json"))
        assertEquals(AlertDisplay.BELL, AlertDisplay.of(null))
        assertEquals(AlertDisplay.OFF, AlertDisplay.of("off"))
    }

    private val day = AlertBook.GRACE_MS

    @Test
    fun aGameBoughtLongAfterItGotItsAndroidVersionIsNotNews() {
        val arrived = start.checked(setOf(1, 2, 9), owned = setOf(1), wished = setOf(2), now = 20)
        val bought = arrived.checked(setOf(1, 2, 9), owned = setOf(1, 9), wished = setOf(2), now = 90 * day)
        assertTrue(bought.alerts.isEmpty())
        assertTrue(9 in bought.known)
        assertTrue(bought.seenAt.isEmpty())
    }

    @Test
    fun aGameWishedForLongAfterItGotItsAndroidVersionIsNotNews() {
        val arrived = start.checked(setOf(1, 2, 9), owned = setOf(1), wished = null, now = 20)
        val wished = arrived.checked(setOf(1, 2, 9), owned = setOf(1), wished = setOf(9), now = 90 * day)
        assertTrue(wished.alerts.isEmpty())
        assertTrue(9 in wished.known)
    }

    @Test
    fun withAWishlistThatIsEmptyOrPrivateAnUnwantedAppIsStillSettled() {
        val arrived = start.checked(setOf(1, 2, 9), owned = setOf(1), wished = null, now = 20)
        assertTrue(9 !in arrived.known)
        val settled = arrived.checked(setOf(1, 2, 9), owned = setOf(1), wished = null, now = 21 + day)
        assertTrue(9 in settled.known)
        assertTrue(settled.checked(setOf(1, 2, 9), owned = setOf(1, 9), wished = null, now = 22 + day).alerts.isEmpty())
    }

    @Test
    fun aGameOwnedBeforeItGetsItsAndroidVersionIsNewsEvenMonthsLater() {
        val book = start.checked(setOf(1, 2, 9), owned = setOf(1, 9), wished = null, now = 90 * day)
        assertEquals(listOf(9), book.alerts.map { it.appId })
    }

    @Test
    fun timeWithoutTheLibraryReadDoesNotCount() {
        val blind = start.checked(setOf(1, 2, 9), owned = null, wished = null, now = 20)
        val read = blind.checked(setOf(1, 2, 9), owned = setOf(1, 9), wished = null, now = 90 * day)
        assertEquals(listOf(9), read.alerts.map { it.appId })
    }

    @Test
    fun aBookFromBeforeSettlesWhatItLeftNewAndKeepsTheRest() {
        val old = AlertBook.fromJson("""{"known":[1,2],"maybe":[7]}""")
        assertEquals(1, old.rules)
        val updated = old.checked(setOf(1, 2, 7, 8, 9), owned = setOf(1, 9), wished = null, now = 20)
        assertTrue(updated.known.containsAll(setOf(7, 8)))
        assertEquals(listOf(9), updated.alerts.map { it.appId })
        assertEquals(AlertBook.RULES, updated.rules)
        assertTrue(updated.checked(setOf(1, 2, 7, 8, 9), owned = setOf(1, 7, 8, 9), wished = null, now = 30).alerts.map { it.appId } == listOf(9))
    }

    @Test
    fun aBookFromBeforeIsNotSettledUntilTheLibraryIsRead() {
        val old = AlertBook.fromJson("""{"known":[1,2]}""")
        val blind = old.checked(setOf(1, 2, 7), owned = null, wished = null, now = 20)
        assertEquals(1, blind.rules)
        assertTrue(7 !in blind.known)
    }

    @Test
    fun aDoubtfulAppIsKeptWhileAListIsMissingAndForgottenWhenItLeavesTheCatalog() {
        val doubtful = start.checked(setOf(1, 2, 8), owned = setOf(1), wished = setOf(2), now = 20)
        assertTrue(8 in doubtful.maybe)
        assertTrue(8 in doubtful.checked(setOf(1, 2, 8), owned = null, wished = setOf(2), now = 30).maybe)
        assertTrue(8 !in doubtful.checked(setOf(1, 2), owned = setOf(1), wished = setOf(2), now = 30).maybe)
    }

    @Test
    fun `a withdrawn game that comes back is not told as a new Android version`() {
        val book = AlertBook().checked(setOf(1, 2), owned = setOf(1, 9), wished = null, now = 0).settled(setOf(9))
        assertEquals(emptyList<AndroidAlert>(), book.checked(setOf(1, 2, 9), owned = setOf(1, 9), wished = null, now = 1).alerts)
        // Without a first look there is nothing to compare with yet.
        assertEquals(AlertBook(), AlertBook().settled(setOf(9)))
    }
}
