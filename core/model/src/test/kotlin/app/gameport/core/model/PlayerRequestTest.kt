package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerRequestTest {
    private val now = java.time.Instant.parse("2026-12-20T00:00:00Z").toEpochMilli()
    private val library = setOf(10, 20)

    private fun entry(id: Int = 1, appId: Int = 10, text: String = "Please test", expires: String = "2026-12-25T00:00:00Z") =
        """{"id":$id,"appId":$appId,"text":"$text","expiresAt":"$expires"}"""

    private fun answer(vararg entries: String) = """{"requests":[${entries.joinToString(",")}]}"""

    @Test fun readsAValidAnswerAndIgnoresUnknownFields() {
        val read = PlayerRequests.parse("""{"requests":[{"id":12,"appId":10,"text":"Hello","expiresAt":"2026-12-25T00:00:00Z","extra":{"a":1}}],"more":true}""", library, now)
        assertEquals(listOf(PlayerRequest(12, 10, "Hello", java.time.Instant.parse("2026-12-25T00:00:00Z").toEpochMilli())), read)
    }

    @Test fun emptyListIsFine() = assertEquals(emptyList<PlayerRequest>(), PlayerRequests.parse("""{"requests":[]}""", library, now))

    @Test fun moreThanThreeIsRejected() =
        assertNull(PlayerRequests.parse(answer(entry(1), entry(2), entry(3), entry(4)), library, now))

    @Test fun textIsCutAndControlCharactersDropped() {
        val long = "a".repeat(500)
        assertEquals(240, PlayerRequests.parse(answer(entry(text = long)), library, now)!!.single().text.length)
        val dirty = PlayerRequests.parse(answer(entry(text = "Hi\\u0007 the\\u202Ere\\nok")), library, now)!!.single().text
        assertEquals("Hi there ok", dirty)
    }

    @Test fun textOfControlCharactersOnlyIsRejected() = assertNull(PlayerRequests.parse(answer(entry(text = "\\u0001\\u0002")), library, now))

    @Test fun malformedIsRejectedEntirely() {
        assertNull(PlayerRequests.parse("not json", library, now))
        assertNull(PlayerRequests.parse("""{"other":[]}""", library, now))
        assertNull(PlayerRequests.parse("""{"requests":{}}""", library, now))
        assertNull(PlayerRequests.parse("""{"requests":[{"id":"1","appId":10,"text":"x","expiresAt":"2026-12-25T00:00:00Z"}]}""", library, now))
        assertNull(PlayerRequests.parse("""{"requests":[{"id":1.5,"appId":10,"text":"x","expiresAt":"2026-12-25T00:00:00Z"}]}""", library, now))
        assertNull(PlayerRequests.parse("""{"requests":[{"id":1,"appId":10,"text":"x","expiresAt":"tomorrow"}]}""", library, now))
        assertNull(PlayerRequests.parse("""{"requests":[{"id":1,"appId":10,"text":5,"expiresAt":"2026-12-25T00:00:00Z"}]}""", library, now))
        // One bad entry among good ones spoils the answer.
        assertNull(PlayerRequests.parse(answer(entry(1), """{"id":2}"""), library, now))
    }

    @Test fun expiredAndUnknownGamesAreLeftOut() {
        val read = PlayerRequests.parse(answer(entry(1, 10, expires = "2026-12-19T00:00:00Z"), entry(2, 99), entry(3, 20)), library, now)!!
        assertEquals(listOf(3), read.map { it.id })
    }

    @Test fun throttleAsksOnceEverySixHoursAndRetriesAfterHalfAnHour() {
        val h = 60 * 60 * 1000L
        assertTrue(RequestThrottle.due(now, null, null))
        assertFalse(RequestThrottle.due(now, now - 5 * h, null))
        assertTrue(RequestThrottle.due(now, now - 6 * h, null))
        assertFalse(RequestThrottle.due(now, now - 7 * h, now - 10 * 60 * 1000L))
        assertTrue(RequestThrottle.due(now, now - 7 * h, now - 30 * 60 * 1000L))
        // A clock that went back does not block for ever.
        assertTrue(RequestThrottle.due(now, now + h, now + h))
    }

    @Test fun dismissAndDeclineHideTheRequest() {
        val a = PlayerRequest(1, 10, "x", now + 1000)
        val b = PlayerRequest(2, 10, "y", now + 1000)
        val other = PlayerRequest(3, 20, "z", now + 1000)
        val all = listOf(a, b, other)
        var book = RequestBook()
        assertEquals(listOf(a, b), book.visible(all, 10, now))
        book = book.understood(1)
        assertEquals(listOf(b), book.visible(all, 10, now))
        book = book.cannotTest(2)
        assertEquals(emptyList<PlayerRequest>(), book.visible(all, 10, now))
        assertEquals(setOf(2), book.undelivered)
        assertEquals(emptySet<Int>(), book.declineSent(2).undelivered)
        assertEquals(emptyList<PlayerRequest>(), book.visible(all, 10, now + 5000))
    }

    @Test fun pruneForgetsGoneRequestsButKeepsAnUndeliveredDecline() {
        val book = RequestBook(dismissed = setOf(1, 5), declined = setOf(2, 6), undelivered = setOf(6)).pruned(setOf(1, 2))
        assertEquals(setOf(1), book.dismissed)
        assertEquals(setOf(2, 6), book.declined)
        assertEquals(setOf(6), book.undelivered)
    }
}
