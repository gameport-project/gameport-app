package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortVoteTest {
    @Test
    fun `an answer waits until it is sent, and the last one replaces the one before`() {
        val book = PortVoteBook().answered("doom3quest", works = true, version = "1.0", send = true)
            .answered("doom3quest", works = false, version = "1.1", send = true)
        assertEquals(mapOf("doom3quest" to PortVote(false, "1.1", sent = false)), book.unsent())
        assertTrue(book.sent("doom3quest", PortVote(false, "1.1", sent = false)).unsent().isEmpty())
    }

    @Test
    fun `an answer changed while the old one was going still waits`() {
        val book = PortVoteBook().answered("jkxr", works = false, version = null, send = true)
        assertEquals(book, book.sent("jkxr", PortVote(true, null, sent = false)))
    }

    @Test
    fun `an answer that is not shared is never to be sent`() {
        assertTrue(PortVoteBook().answered("jkxr", works = true, version = null, send = false).unsent().isEmpty())
    }

    @Test
    fun `the book is read back, and a broken one is empty`() {
        val book = PortVoteBook().answered("jkxr", works = true, version = "2", send = true)
        assertEquals(book, PortVoteBook.fromJson(book.toJson()))
        assertEquals(PortVoteBook(), PortVoteBook.fromJson("{"))
        assertEquals(PortVoteBook(), PortVoteBook.fromJson(null))
    }

    @Test
    fun `the message carries only what the relay takes, and no app id`() {
        val message = PortVoteMessage("jkxr", false, "1.4", "0.9.5", "quest", "0123456789abcdef0123456789abcdef", model = "Quest 3").toJson()
        assertEquals("""{"v":1,"port":"jkxr","verdict":"fails","app":"0.9.5","device":"quest","voter":"0123456789abcdef0123456789abcdef","version":"1.4","model":"Quest 3"}""", message)
    }

    @Test
    fun `what the relay says is read for the port asked, and nothing else`() {
        val text = """{"v":1,"port":"jkxr","works":2,"fails":1,"reports":[{"device":"quest","model":"Quest 3","verdict":"works","version":"1.4","n":2,"day":"2026-12-30","new":1}]}"""
        val read = PortReports.parse(text, "jkxr")!!
        assertEquals(2, read.works)
        assertEquals("1.4", read.reports.single().version)
        assertNull(PortReports.parse(text, "doom3quest"))
        assertNull(PortReports.parse("""{"error":"not found"}""", "jkxr"))
        assertNull(PortReports.parse(null, "jkxr"))
    }
}
