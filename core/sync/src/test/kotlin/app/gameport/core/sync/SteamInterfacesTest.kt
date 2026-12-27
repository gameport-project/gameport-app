package app.gameport.core.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class SteamInterfacesTest {
    @Test
    fun `interface versions are found between binary data`() {
        val bytes = "\u0000\u0001SteamClient022\u0000junk\u0002SteamUser023\u0000STEAMHTMLSURFACE_INTERFACE_VERSION_005\u0000".toByteArray(Charsets.ISO_8859_1)
        assertEquals(listOf("STEAMHTMLSURFACE_INTERFACE_VERSION_005", "SteamClient022", "SteamUser023"), SteamInterfaces.find(bytes))
    }

    @Test
    fun `nothing is found when there is no version`() {
        assertEquals(emptyList<String>(), SteamInterfaces.find("Steam without digits".toByteArray()))
    }

    @Test
    fun `every form of a version is read whole`() {
        val names = listOf("STEAMAPPS_INTERFACE_VERSION009", "STEAMTIMELINE_INTERFACE_V004", "STEAMTV_INTERFACE_V001", "STEAMVIDEO_INTERFACE_V007", "SteamNetworkingSocketsSerialized005")
        assertEquals(names, SteamInterfaces.find(names.joinToString("\u0000", "\u0000", "\u0000").toByteArray()))
    }

    private fun shim(vararg names: String) = SteamInterfaces.offered(names.joinToString("\u0000", "\u0000", "\u0000").toByteArray().inputStream())

    @Test
    fun `an interface the shim recognises by the start of its name is offered`() {
        val shim = shim("SteamGameServerStats", "SteamNetworkingMessages", "SteamParties", "STEAMVIDEO_INTERFACE", "SteamGameServer", "SteamGameServer015")
        for (name in listOf("SteamGameServerStats001", "SteamNetworkingMessages002", "SteamParties002", "STEAMVIDEO_INTERFACE_V007")) assertEquals(name, SteamInterfaces.Answer.ANY_VERSION, shim.answerTo(name))
    }

    @Test
    fun `a version whose table the shim does not name is told apart, and so is an interface it does not know`() {
        val shim = shim("SteamUser", "SteamUser022", "SteamUser023", "STEAMUGC_INTERFACE_VERSION", "STEAMUGC_INTERFACE_VERSION021", "%s SteamFuture", "15ISteamUser024")
        assertEquals(SteamInterfaces.Answer.SAME, shim.answerTo("SteamUser023"))
        assertEquals(SteamInterfaces.Answer.SAME, shim.answerTo("STEAMUGC_INTERFACE_VERSION021"))
        assertEquals(SteamInterfaces.Answer.OTHER_VERSION, shim.answerTo("SteamUser024"))
        assertEquals(SteamInterfaces.Answer.OTHER_VERSION, shim.answerTo("STEAMUGC_INTERFACE_VERSION022"))
        for (unknown in listOf("SteamFuture001", "SteamUserThing001", "STEAMFUTURE_INTERFACE_VERSION001")) assertEquals(unknown, SteamInterfaces.Answer.NONE, shim.answerTo(unknown))
    }

    @Test
    fun `a name is read whole wherever the blocks end`() {
        for (before in 64 * 1024 - 100..64 * 1024 + 100) {
            val bytes = ByteArray(before) + "SteamUser023".toByteArray()
            assertEquals("$before", listOf("SteamUser023"), SteamInterfaces.find(bytes))
            assertEquals("$before", SteamInterfaces.Answer.SAME, SteamInterfaces.offered(bytes.inputStream()).answerTo("SteamUser023"))
            val inside = ByteArray(before) + "ISteamUser023".toByteArray() + ByteArray(200)
            assertEquals("$before", SteamInterfaces.Answer.NONE, SteamInterfaces.offered(inside.inputStream()).answerTo("SteamUser023"))
        }
    }
}
