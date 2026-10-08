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

    private fun ids(filters: PortFilters, installed: Set<String> = emptySet()) = ports.filtered(filters, installed).map { it.manifest.id }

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
    fun `a platform keeps the ports with a source from it`() {
        assertEquals(listOf("b"), ids(PortFilters(platforms = setOf(SourcePlatform.N64))))
        assertEquals(listOf("a", "c"), ids(PortFilters(platforms = setOf(SourcePlatform.PC_STEAM))))
        assertEquals(listOf("a", "b", "c"), ids(PortFilters(platforms = setOf(SourcePlatform.PC_STEAM, SourcePlatform.N64))))
    }

    @Test
    fun `the filters add up`() {
        assertEquals(listOf("b"), ids(PortFilters(onlyVerified = true)))
        assertEquals(emptyList<String>(), ids(PortFilters(onlyVerified = true, platforms = setOf(SourcePlatform.PC_STEAM))))
        assertEquals(listOf("c"), ids(PortFilters(onlyInstalled = true), installed = setOf("c")))
        assertEquals(listOf("b"), ids(PortFilters(categories = setOf("decomp"))))
    }

    @Test
    fun `the offered platforms are the ones the ports have, in a fixed order`() {
        assertEquals(listOf(SourcePlatform.PC_STEAM, SourcePlatform.N64), ports.availablePlatforms())
        assertEquals(listOf("decomp", "source-port"), ports.availableCategories())
    }

    @Test
    fun `active filters are counted for the badge of the button`() {
        assertEquals(0, PortFilters(query = "x").activeCount)
        assertEquals(3, PortFilters(platforms = setOf("n64", "wii"), onlyVerified = true).activeCount)
    }

    @Test
    fun `the brand of headset keeps the ports made for it`() {
        fun made(id: String, vararg families: String) = entry(id, id).let { it.copy(manifest = it.manifest.copy(compat = families.map { f -> DeviceCompat(f) })) }
        val all = listOf(made("meta-only", "meta"), made("both", "meta", "pico"), made("pico-only", "pico"))
        assertEquals(listOf("both", "pico-only"), all.filtered(PortFilters(families = setOf("pico"))).map { it.manifest.id })
        assertEquals(listOf("meta", "pico"), all.availableFamilies())
        assertEquals(1, PortFilters(families = setOf("pico")).activeCount)
    }
}
