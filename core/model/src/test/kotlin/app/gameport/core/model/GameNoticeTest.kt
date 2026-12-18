package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameNoticeTest {
    private val relay = """
        {"v":1,"notices":[
          {"appId":1215950,"id":"post-processing","name":"Getaway Storm","tone":"warning","devices":[],"codes":[],
           "title":{"en":"Turn off post-processing","fr":"Désactiver le post-traitement"},
           "text":{"en":"the game works, but its post-processing causes artifacts.","fr":"le jeu fonctionne, mais son post-traitement provoque des artefacts."}},
          {"appId":1215950,"id":"tip","name":"Getaway Storm","tone":"info","devices":["Pico 4"],"codes":["A8110"],
           "title":{"en":"T","fr":"T"},"text":{"en":"t","fr":"t"}},
          {"appId":7,"id":"other","name":"Other","title":{"en":"O","fr":"O"},"text":{"en":"o","fr":"o"}}
        ]}
    """.trimIndent()

    private val list = GameNoticeList.fromRelay(relay)!!

    @Test
    fun `the list of the relay is read, with the tone of a message and a warning as the default`() {
        assertEquals(3, list.notices.size)
        assertFalse(list.forGame(1215950)[0].isInfo)
        assertTrue(list.forGame(1215950)[1].isInfo)
        assertEquals("warning", list.forGame(7).single().tone)
        assertEquals("Désactiver le post-traitement", list.forGame(1215950)[0].title["fr"])
    }

    @Test
    fun `a text that is not the list, or another version of it, never replaces a good one`() {
        assertNull(GameNoticeList.fromRelay("not json"))
        assertNull(GameNoticeList.fromRelay("""{"v":2,"notices":[]}"""))
        assertEquals(emptyList<GameNotice>(), GameNoticeList.fromRelay("""{"v":1,"notices":[]}""")!!.notices)
    }

    @Test
    fun `a message limited to some devices is left out for the others`() {
        val quest = list.forDevice(setOf("quest", "Quest 3"))
        assertEquals(listOf("post-processing"), quest.forGame(1215950).map { it.id })
        val pico = list.forDevice(setOf("pico", "A8110"))
        assertEquals(listOf("post-processing", "tip"), pico.forGame(1215950).map { it.id })
    }

    @Test
    fun `every message not yet acknowledged is told at once when the game starts`() {
        assertEquals(listOf("post-processing", "tip"), list.pending(1215950, emptySet()).map { it.id })
        val told = setOf(GameNoticeList.toldKey(1215950, "post-processing"))
        assertEquals(listOf("tip"), list.pending(1215950, told).map { it.id })
        assertTrue(list.pending(1215950, told + GameNoticeList.toldKey(1215950, "tip")).isEmpty())
        // A game with no message has nothing to tell.
        assertTrue(list.pending(1, emptySet()).isEmpty())
    }

    @Test
    fun `another id is another message, told again, and the same id with other words is not`() {
        val told = setOf(list.forGame(1215950)[0].toldKey)
        val reworded = GameNoticeList(list.notices.map { if (it.id == "post-processing") it.copy(text = mapOf("en" to "changed.", "fr" to "changé.")) else it })
        assertEquals(listOf("tip"), reworded.pending(1215950, told).map { it.id })
        val renamed = GameNoticeList(list.notices.map { if (it.id == "post-processing") it.copy(id = "turn-it-off") else it })
        assertEquals(listOf("turn-it-off", "tip"), renamed.pending(1215950, told).map { it.id })
    }

    @Test
    fun `the list is checked for a missing language and a semicolon`() {
        assertTrue(list.problems(listOf("en", "fr")).isEmpty())
        val bad = GameNoticeList(listOf(list.notices[0].copy(text = mapOf("en" to "a; b"), title = mapOf("en" to "T", "fr" to "T"))))
        val problems = bad.problems(listOf("en", "fr"))
        assertTrue(problems.joinToString("\n"), problems.any { "semicolon" in it } && problems.any { "no text in fr" in it })
    }
}
