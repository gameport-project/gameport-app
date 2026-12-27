package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameFileChoiceTest {
    private fun file(path: String, size: Long = 1000) = GameFile(path, size, size)

    private val game = listOf(
        file("AndroidManifest.xml"), file("classes.dex"), file("classes2.dex"), file("lib/arm64-v8a/libUnreal.so", 158_000_000), file("lib/arm64-v8a/libsteam_api.so"),
        file("lib/armeabi-v7a/libUnreal.so"), file("lib/arm64-v8a/libsteamclient.so"), file("lib/arm64-v8a/libXrApiLayer_gameport.so"), file("assets/UECommandLine.txt"),
        file("assets/gameport/steam.cfg"), file("assets/gameport/achievements_earned.json"), file("assets/main.obb.png", 900_000_000), file("res/icon.png"), file("resources.arsc"), file("META-INF/CERT.RSA"),
    )

    @Test
    fun `only the code and the settings of the game are offered, never what GamePort wrote in it`() {
        assertEquals(
            listOf("AndroidManifest.xml", "classes.dex", "classes2.dex", "lib/arm64-v8a/libsteam_api.so", "lib/arm64-v8a/libUnreal.so", "assets/UECommandLine.txt"),
            GameFileChoice.offered(game).map { it.path },
        )
    }

    @Test
    fun `a file of GamePort is not offered even when it is asked for`() {
        val wanted = setOf("steam.cfg", "libsteamclient.so", "achievements_earned.json")
        val offered = GameFileChoice.offered(game, wanted)
        assertTrue(offered.none { it.name in wanted })
        assertTrue(GameFileChoice.ticked(offered, wanted).isEmpty())
    }

    @Test
    fun `the files asked for come first and are ticked`() {
        val offered = GameFileChoice.offered(game, setOf("libUnreal.so"))
        assertEquals("lib/arm64-v8a/libUnreal.so", offered.first().path)
        assertEquals(setOf("lib/arm64-v8a/libUnreal.so"), GameFileChoice.ticked(offered, setOf("libUnreal.so")))
    }

    @Test
    fun `a path held by two packages of the game is offered once, and a strange name not at all`() {
        val offered = GameFileChoice.offered(listOf(file("classes.dex", 5), file("classes.dex", 6), file("lib/arm64-v8a/lib<x>.so"), file("lib/arm64-v8a/libé.so")))
        assertEquals(listOf(GameFile("classes.dex", 5, 5)), offered)
    }

    @Test
    fun `the engine of a large game goes, several of them do not`() {
        assertFalse(GameFileChoice.tooLarge(listOf(file("a", 400_000_000))))
        assertTrue(GameFileChoice.tooLarge(listOf(file("a", 400_000_000), file("b", 200_000_000))))
        // Kept compressed in the package, a file takes the same room in the zip.
        assertTrue(GameFileChoice.tooLarge(listOf(GameFile("a", 700_000_000, 300_000_000))))
        assertFalse(GameFileChoice.tooLarge(listOf(GameFile("a", 700_000_000, 280_000_000))))
    }

    @Test
    fun `the files asked for are read from the relay's list`() {
        val list = GameDefaultsList.fromRelay("""{"v":1,"games":{"3504270":{"wanted_files":"libUnreal.so,classes.dex,../x"},"5":{"passthrough":"on"}}}""")!!
        assertEquals(mapOf(3504270 to setOf("libUnreal.so", "classes.dex")), list.wantedFiles)
        assertEquals(setOf(5), list.passthrough)
    }
}
