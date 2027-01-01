package app.gameport.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Test

class PortFiltersTest {
    private fun entry(
        id: String,
        name: String,
        platform: String = SourcePlatform.PC_STEAM,
        category: String = "source-port",
        compatibility: Compatibility = Compatibility.ANNOUNCED,
        summary: String = "",
    ) = PortEntry(
        PortManifest(
            schemaVersion = 1, id = id, name = name, summary = mapOf("fr" to summary), category = category, formFactors = listOf("vr"),
            apk = ApkSpec(ApkSource("github-release", "o/r"), "*.apk"),
            data = DataSpec(sources = listOf(DataSource("s", if (platform == SourcePlatform.PC_STEAM) "steam" else "user-file", platform, appId = 1))),
        ),
        compatibility, installable = true,
    )

    private val ports = listOf(
        entry("a", "SourceVR", summary = "Half-Life 2 en réalité virtuelle"),
        entry("b", "GoldenEye VR", SourcePlatform.N64, "decomp", Compatibility.VERIFIED, "ROM Nintendo"),
        entry("c", "Quake II Quest"),
    )

    private fun ids(filters: PortFilters, updated: Set<String> = emptySet()) = ports.filtered(filters, updated).map { it.manifest.id }

    @Test
    fun `no filter keeps everything`() {
        assertEquals(listOf("a", "b", "c"), ids(PortFilters()))
    }

    @Test
    fun `a search finds a word in the name or in what the port says, without case or accents`() {
        assertEquals(listOf("a"), ids(PortFilters(query = "source")))
        assertEquals(listOf("a"), ids(PortFilters(query = "REALITE")))
        assertEquals(listOf("b"), ids(PortFilters(query = "nintendo")))
    }

    @Test
    fun `each word of a search must be there`() {
        assertEquals(listOf("c"), ids(PortFilters(query = "quake quest")))
        assertEquals(emptyList<String>(), ids(PortFilters(query = "quake golden")))
    }

    @Test
    fun `each port takes one thing, nothing, a game of Steam or a file of the player`() {
        fun asking(id: String, vararg sources: DataSource, anyOf: List<String> = emptyList()) = entry(id, id).let {
            it.copy(manifest = it.manifest.copy(data = DataSpec(sources = sources.toList(), anyOf = anyOf)))
        }
        fun steam(id: String = "s", required: Boolean = true) = DataSource(id, "steam", required = required)
        fun own(id: String = "f", required: Boolean = true) = DataSource(id, "user-file", required = required)
        val all = listOf(
            asking("alone"),
            asking("optional", own(required = false)),
            asking("steam", steam(), own(required = false)),
            asking("either", steam(required = false), own(required = false), anyOf = listOf("s", "f")),
            asking("both", steam(), own()),
            asking("rom", own()),
        )
        fun kept(vararg needs: PortNeed) = all.filtered(PortFilters(needs = needs.toSet())).map { it.manifest.id }
        assertEquals(listOf("alone", "optional"), kept(PortNeed.NOTHING))
        assertEquals(listOf("steam", "either"), kept(PortNeed.STEAM_GAME))
        assertEquals(listOf("both", "rom"), kept(PortNeed.OWN_FILE))
    }

    @Test
    fun `a port type keeps its ports, and only the types present are offered`() {
        assertEquals(listOf("b"), ids(PortFilters(categories = setOf("decomp"))))
        assertEquals(listOf("a", "b", "c"), ids(PortFilters(categories = setOf("decomp", "source-port"))))
        assertEquals(listOf("decomp", "source-port"), ports.presentCategories())
        assertEquals(1, PortFilters(categories = setOf("decomp")).activeCount)
    }

    @Test
    fun `the switches add up`() {
        assertEquals(listOf("b"), ids(PortFilters(onlyVerified = true)))
        assertEquals(listOf("c"), ids(PortFilters(onlyUpdates = true), updated = setOf("c")))
        assertEquals(emptyList<String>(), ids(PortFilters(onlyUpdates = true, onlyVerified = true), updated = setOf("c")))
        val released = ports.map { if (it.manifest.id == "a") it.copy(manifest = it.manifest.copy(status = "released")) else it.copy(manifest = it.manifest.copy(status = "beta")) }
        assertEquals(listOf("a"), released.filtered(PortFilters(statuses = setOf("released"))).map { it.manifest.id })
    }

    @Test
    fun `active filters are counted for the badge of the button`() {
        assertEquals(0, PortFilters(query = "x").activeCount)
        assertEquals(4, PortFilters(needs = PortNeed.entries.toSet(), statuses = setOf("beta")).activeCount)
    }

    private fun announced(id: String, form: String, vararg families: String) = entry(id, id).let { base ->
        base.copy(manifest = base.manifest.copy(formFactors = listOf(form), compat = families.map { DeviceCompat(it, level = "announced") }))
    }

    @Test
    fun `a family keeps the ports naming it or every headset, and the way of playing is told apart`() {
        val all = listOf(announced("meta-only", "vr", "meta"), announced("both", "vr", "meta", "pico"), announced("any", "vr", "openxr"), announced("flat", "flat"))
        fun kept(filters: PortFilters) = all.filtered(filters).map { it.manifest.id }
        assertEquals(listOf("both", "any"), kept(PortFilters(families = setOf("pico"))))
        assertEquals(listOf("flat"), kept(PortFilters(forms = setOf("flat"))))
        assertEquals(listOf("meta", "pico"), all.announcedFamilies())
        assertEquals(true, all.hasFlatPorts())
    }
}
