package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameDefaultsListTest {
    @Test
    fun `the Steam Frame identity is off unless the list names the game or the player turns it on, and the player has the last word`() {
        val id = "steam_frame_identity"
        assertEquals(emptyList<String>(), Workarounds.active(10, emptyMap(), emptySet()))
        assertEquals(emptyList<String>(), Workarounds.active(10, mapOf(id to WorkaroundMode.AUTO), emptySet()))
        assertEquals(listOf(id), Workarounds.active(10, emptyMap(), setOf(id)))
        assertEquals(listOf(id), Workarounds.active(10, mapOf(id to WorkaroundMode.AUTO), setOf(id)))
        assertEquals(emptyList<String>(), Workarounds.active(10, mapOf(id to WorkaroundMode.OFF), setOf(id)))
        assertEquals(listOf(id), Workarounds.active(10, mapOf(id to WorkaroundMode.ON), emptySet()))
        assertTrue(id in Workarounds.PLAYER_CHOICE)
    }

    @Test
    fun `the options of the Steam microphone are off for every game unless the list or the player turns it on`() {
        for (id in listOf("steam_voice_call", "steam_voice_off")) {
            assertEquals(emptyList<String>(), Workarounds.active(3504270, emptyMap(), emptySet()))
            assertEquals(listOf(id), Workarounds.active(10, mapOf(id to WorkaroundMode.ON), emptySet()))
            assertEquals(listOf(id), Workarounds.active(10, emptyMap(), setOf(id)))
            assertEquals(emptyList<String>(), Workarounds.active(10, mapOf(id to WorkaroundMode.OFF), setOf(id)))
        }
    }

    @Test
    fun `the choices with words of their own have them in both languages, written without a semicolon`() {
        assertEquals(setOf("steam_frame_identity", "steam_voice_call", "steam_voice_off"), Workarounds.DEFAULT_TEXT.keys)
        // The official Steam client gets the account's session: only the player's own choice turns it on, and the list never does.
        assertTrue(OfficialSteamClient.allowed(GameSettings(officialClientAccount = 5), 5))
        assertEquals(false, OfficialSteamClient.allowed(GameSettings(officialClientAccount = 5), 6))
        assertEquals(false, OfficialSteamClient.allowed(GameSettings(), 5))
        assertEquals(false, OfficialSteamClient.allowed(GameSettings(), 0))
        assertEquals(emptyList<String>(), Workarounds.active(10, mapOf(OfficialSteamClient.ID to WorkaroundMode.ON), setOf(OfficialSteamClient.ID)))
        for (words in Workarounds.DEFAULT_TEXT.values) {
            listOf(words.nameEn, words.nameFr, words.textEn, words.textFr).forEach {
                assertTrue(it.isNotBlank())
                assertTrue("no semicolon in: $it", ';' !in it)
            }
            assertTrue("the words never name the headset", listOf(words.textEn, words.textFr).none { it.contains("headset", ignoreCase = true) || it.contains("casque", ignoreCase = true) })
        }
    }

    @Test
    fun `workarounds are read with their words and by family`() {
        val list = GameDefaultsList.fromRelay("""{"v":1,"workarounds":{"presence":{"name_en":"A","name_fr":"B","text_en":"C","text_fr":"D"},"Bad id":{"name_en":"x","name_fr":"y"}},"games":{"10":{"workarounds_meta":"presence,steam_frame_gpu","workarounds_pico":"steam_frame_gpu"}}}""")!!
        assertEquals(setOf("presence"), list.workarounds.keys)
        assertEquals("B", list.workarounds.getValue("presence").name(french = true))
        assertEquals(setOf("presence", "steam_frame_gpu"), list.workaroundsFor(10, "meta"))
        assertEquals(setOf("steam_frame_gpu"), list.workaroundsFor(10, "pico"))
        assertEquals(emptySet<String>(), list.workaroundsFor(10, null))
        assertEquals(listOf("steam_frame_gpu"), Workarounds.active(10, mapOf("presence" to WorkaroundMode.OFF), list.workaroundsFor(10, "meta")))
        assertEquals(listOf("presence"), Workarounds.active(10, mapOf("presence" to WorkaroundMode.ON), emptySet()))
        // Built in: without any list, and no choice of the player turns it off.
        assertEquals(listOf("steam_frame_gpu"), Workarounds.active(3743090, mapOf("steam_frame_gpu" to WorkaroundMode.OFF), emptySet()))
        assertEquals(emptyList<String>(), Workarounds.active(10, emptyMap(), emptySet()))
    }

    @Test
    fun `the stand-in is read from the list by family, and is never asked of the layer`() {
        val list = GameDefaultsList.fromRelay("""{"v":1,"games":{"1608400":{"workarounds_meta":"ovrplugin_stand_in,steam_frame_identity"}}}""")!!
        assertEquals(true, OvrPluginStandIn.listed(list, 1608400, "meta"))
        assertEquals(false, OvrPluginStandIn.listed(list, 1608400, "pico"))
        assertEquals(false, OvrPluginStandIn.listed(list, 1608400, null))
        assertEquals(false, OvrPluginStandIn.listed(list, 7, "meta"))
        assertEquals(listOf("steam_frame_identity"), Workarounds.active(1608400, emptyMap(), list.workaroundsFor(1608400, "meta")))
    }

    @Test
    fun `a malformed block of workarounds leaves the rest of the list`() {
        val list = GameDefaultsList.fromRelay("""{"v":1,"workarounds":"no","games":{"10":{"passthrough":"on"}}}""")!!
        assertEquals(setOf(10), list.passthrough)
        assertEquals(emptyMap<String, WorkaroundText>(), list.workarounds)
    }

    @Test
    fun `the ids the app knows are the ones of the layer`() {
        val header = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, "xrlayer/workarounds.h") }.first { it.exists() }.readText()
        val declared = Regex("""kWorkarounds\[\] = \{(.*?)\n\};""", RegexOption.DOT_MATCHES_ALL).find(header)!!.groupValues[1]
        assertEquals(Workarounds.KNOWN, declared.lines().mapNotNull { Regex("""^\s*"([a-z0-9_]+)",""").find(it)?.groupValues?.get(1) })
    }

    @Test
    fun `the games the console says declare the passthrough are read`() {
        val list = GameDefaultsList.fromRelay("""{"v":1,"games":{"804530":{"passthrough":"on"},"3748900":{"passthrough":"on"}}}""")
        assertEquals(setOf(804530, 3748900), list?.passthrough)
    }

    @Test
    fun `an empty answer is a list with no game, not a bad answer`() {
        assertEquals(GameDefaultsList(), GameDefaultsList.fromRelay("""{"v":1,"games":{}}"""))
    }

    @Test
    fun `a setting or a value this version does not know is left out, and so is an id that is not a number`() {
        val text = """{"v":1,"games":{"1":{"passthrough":"maybe"},"2":{"future":"on"},"x":{"passthrough":"on"},"3":{"passthrough":"on","future":"on"}}}"""
        assertEquals(setOf(3), GameDefaultsList.fromRelay(text)?.passthrough)
    }

    @Test
    fun `an answer that is not the relay's never replaces the list in use`() {
        for (bad in listOf(null, "", "not json", """{"v":2,"games":{}}""", """{"games":{}}""", """{"v":1}""", """{"v":1,"games":[1]}""", "[]")) {
            assertNull(bad.toString(), GameDefaultsList.fromRelay(bad))
        }
    }

    @Test
    fun `the arguments of a game are read, an empty line being no argument and an absent one nothing said`() {
        val list = GameDefaultsList.fromRelay("""{"v":1,"games":{"1":{"launch_args":"-vrmode oculus"},"2":{"launch_args":""},"3":{"passthrough":"on"}}}""")
        assertEquals(mapOf(1 to "-vrmode oculus", 2 to ""), list?.launchArgs)
        assertEquals(setOf(3), list?.passthrough)
    }

    @Test
    fun `arguments that are not a short line of the allowed characters are left out, and the rest of the list stays`() {
        val long = "x".repeat(121)
        val text = """{"v":1,"games":{"1":{"launch_args":"$long"},"2":{"launch_args":"<b>"},"3":{"launch_args":"-a\n-b"},"4":{"launch_args":7},"5":{"launch_args":null},"6":{"launch_args":["-vr"]},"7":{"launch_args":"-vr","passthrough":"on"}}}"""
        val list = GameDefaultsList.fromRelay(text)
        assertEquals(mapOf(7 to "-vr"), list?.launchArgs)
        assertEquals(setOf(7), list?.passthrough)
    }

    @Test
    fun `a line of the list with a path or a flag that loads something is ignored whole`() {
        val bad = listOf(
            "-vr /sdcard/x", "a/b", "-xrsdk-pre-init-library x", "-vr -dataFolder x", "-DATAFOLDER=x", "-overrideMonoSearchPath=x", "-monoProfiler x", "--monoprofiler=x",
        )
        for (line in bad) assertEquals(line, emptyMap<Int, String>(), GameDefaultsList.fromRelay("""{"v":1,"games":{"1":{"launch_args":"$line"}}}""")?.launchArgs)
        assertEquals(mapOf(1 to "-vrmode oculus -datafolders"), GameDefaultsList.fromRelay("""{"v":1,"games":{"1":{"launch_args":"-vrmode oculus -datafolders"}}}""")?.launchArgs)
        // Steam's arguments and the ones reported keep the wider rule.
        assertTrue(LaunchOptions.isLine("-dataFolder a/b"))
    }

    @Test
    fun `the controls of a game are read, a word this version does not know being left out`() {
        val list = GameDefaultsList.fromRelay("""{"v":1,"games":{"1":{"controls":"frame"},"2":{"controls":"touch"},"3":{"controls":"banana"}}}""")!!
        assertEquals(PresentedControllers.FRAME, list.controlsFor(1))
        assertEquals(PresentedControllers.TOUCH, list.controlsFor(2))
        assertEquals(PresentedControllers.AUTO, list.controlsFor(3))
        assertEquals(PresentedControllers.AUTO, list.controlsFor(4))
    }
}
