package app.gameport.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Test

class PortGamesTest {
    private fun port(id: String, name: String, vararg sources: DataSource, category: String = "source-port") = PortEntry(
        PortManifest(
            schemaVersion = 1, id = id, name = name, category = category, formFactors = listOf("vr"),
            apk = ApkSpec(ApkSource("github-release", "o/r"), "*.apk"), data = DataSpec(sources = sources.toList()),
        ),
        Compatibility.ANNOUNCED, installable = true,
    )

    private fun steam(id: String, name: String, appId: Int) = DataSource(id, "steam", label = mapOf("en" to name), appId = appId)

    private val ports = listOf(
        port("sourcevr", "SourceVR", steam("hl2", "Half-Life 2", 220), steam("portal", "Portal", 400)),
        port("quake2", "Quake II Quest", steam("q2", "Quake II", 2320), DataSource("own", "user-folder", required = false)),
        port("ge", "GoldenEye VR", DataSource("rom", "user-file", SourcePlatform.N64)),
    )

    @Test
    fun `a port with several games is several games, and a file or folder of the player is none`() {
        assertEquals(listOf("hl2", "portal"), ports[0].manifest.games.map { it.sourceId })
        assertEquals(listOf("q2"), ports[1].manifest.games.map { it.sourceId })
        assertEquals(emptyList<String>(), ports[2].manifest.games.map { it.sourceId })
    }

    private fun List<StoreItem>.names() = map { it.game?.name?.get("en") ?: it.entry.manifest.name }

    @Test
    fun `a port with several games is one cover per game, the others keep their own cover`() {
        assertEquals(listOf("Half-Life 2", "Portal", "Quake II Quest", "GoldenEye VR"), ports.storeItems(PortFilters()).names())
    }

    @Test
    fun `the games and the port all find the port, and a game only the games of its port`() {
        assertEquals(listOf("Half-Life 2"), ports.storeItems(PortFilters(query = "half life")).names())
        assertEquals(listOf("Portal"), ports.storeItems(PortFilters(query = "portal")).names())
        assertEquals(listOf("Half-Life 2", "Portal"), ports.storeItems(PortFilters(query = "source")).names())
        assertEquals(listOf("Half-Life 2", "Portal"), ports.storeItems(PortFilters(query = "sourcevr")).names())
        assertEquals(listOf("Quake II Quest"), ports.storeItems(PortFilters(query = "quake")).names())
        assertEquals(emptyList<String>(), ports.storeItems(PortFilters(query = "zelda")).names())
    }

    @Test
    fun `the filters of the ports narrow the covers too`() {
        val needing = ports.map { if (it.manifest.id == "ge") port("ge", "GoldenEye VR", DataSource("rom", "user-file", SourcePlatform.N64, required = true)) else it }
        assertEquals(listOf("GoldenEye VR"), needing.storeItems(PortFilters(needs = setOf(PortNeed.OWN_FILE))).names())
        assertEquals(emptyList<String>(), needing.storeItems(PortFilters(needs = setOf(PortNeed.OWN_FILE), query = "quake")).names())
        assertEquals(listOf("GoldenEye VR"), ports.storeItems(PortFilters(onlyReady = true), isReady = { it.entry.manifest.id == ports.last().manifest.id }).names())
    }

    @Test
    fun `an install is about the game no other chosen game requires`() {
        val sourcevr = PortEntry(
            ports[0].manifest.copy(data = DataSpec(sources = listOf(steam("hl2", "Half-Life 2", 220), steam("portal", "Portal", 400).copy(requires = listOf("hl2"))))),
            Compatibility.ANNOUNCED, installable = true,
        ).manifest
        assertEquals("portal", sourcevr.primaryGame(setOf("portal", "hl2"))?.sourceId)
        assertEquals("hl2", sourcevr.primaryGame(setOf("hl2"))?.sourceId)
        assertEquals(null, sourcevr.primaryGame(emptySet()))
        assertEquals(null, ports[1].manifest.primaryGame(setOf("q2")))
    }
}
