package app.gameport.feature.ports

import app.gameport.core.catalog.ApkSource
import app.gameport.core.catalog.ApkSpec
import app.gameport.core.catalog.Compatibility
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.DataSpec
import app.gameport.core.catalog.Media
import app.gameport.core.catalog.MediaFile
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.SourcePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PortsNewsTest {
    private fun port(id: String, vararg platforms: String, cover: Boolean = true) = PortEntry(
        PortManifest(
            schemaVersion = 1, id = id, name = id, category = "source-port", formFactors = listOf("vr"),
            media = Media(cover = if (cover) MediaFile("ports/$id/cover.webp", "0", url = "https://example.org/$id") else null),
            apk = ApkSpec(ApkSource("github-release", "o/r"), "*.apk"),
            data = DataSpec(sources = platforms.map { DataSource(it, "user-file", it) }),
        ),
        Compatibility.ANNOUNCED, installable = true,
    )

    @Test
    fun `the brands come once each, the most frequent first, and a platform without a name is left out`() {
        val ports = listOf(port("a", SourcePlatform.N64), port("b", SourcePlatform.PC_STEAM, SourcePlatform.PC_OTHER), port("c", SourcePlatform.WII), port("d", "made-up"), port("e"))
        assertEquals(listOf(SourceBrand.NINTENDO, SourceBrand.PC), brandsOf(ports))
        assertEquals(emptyList<SourceBrand>(), brandsOf(emptyList()))
    }

    @Test
    fun `every platform the catalog names has a brand`() {
        assertEquals(emptyList<String>(), SourcePlatform.ids.filter { brandOf(it) == null })
    }

    @Test
    fun `the covers go from one brand to the next, without a port that has none, and no more than asked`() {
        val ports = listOf(port("pc1", SourcePlatform.PC_STEAM), port("pc2", SourcePlatform.PC_STEAM), port("pc3", SourcePlatform.PC_OTHER), port("n1", SourcePlatform.N64), port("bare", SourcePlatform.N64, cover = false), port("alone"))
        val names = { most: Int -> coversOf(ports, most).map { it.substringAfterLast('/') } }
        assertEquals(listOf("pc1", "n1", "alone", "pc2", "pc3"), names(10))
        assertEquals(listOf("pc1", "n1"), names(2))
        assertEquals(emptyList<String>(), coversOf(emptyList(), 10))
    }

    @Test
    fun `colours count more than light, and the order is kept`() {
        val black = vividness(IntArray(4) { 0xFF000000.toInt() })
        val white = vividness(IntArray(4) { 0xFFFFFFFF.toInt() })
        val red = vividness(IntArray(4) { 0xFFFF0000.toInt() })
        assertTrue(black < white && white < red)
        assertEquals(listOf("b", "d"), mostVivid(listOf("a", "b", "c", "d"), 2) { if (it in setOf("b", "d")) 1.0 else 0.0 })
        assertEquals("few covers all stay", listOf("a", "b"), mostVivid(listOf("a", "b"), 5) { 0.0 })
    }

    @Test
    fun `with the few covers the app carries, a cover is never above or beside itself`() {
        for (covers in 6..24) {
            val rows = List(3) { wallRow(covers, it, 3, 14) }
            for (row in rows) assertTrue(row.zipWithNext().all { (a, b) -> a != b })
            for ((above, below) in rows.zipWithNext()) assertTrue("$covers covers", above.indices.all { above[it] != below[it] })
        }
        assertEquals("no cover, no wall", emptyList<Int>(), wallRow(0, 1, 3, 14))
    }
}
