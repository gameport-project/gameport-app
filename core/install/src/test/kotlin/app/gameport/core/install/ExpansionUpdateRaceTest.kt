package app.gameport.core.install

import app.gameport.hook.ObbRule
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A Unity game updated from version 100 to 120, looked at while the record may still hold the plan of the build before (see hook/OBB-GAMES.md, 2026-12-29). */
class ExpansionUpdateRaceTest {
    @get:Rule val folder = TemporaryFolder()

    private val pkg = "com.example.game"
    private val current = "main.120.$pkg.obb"
    private val aside = current + ObbRule.ASIDE
    private val previous = "main.100.$pkg.obb"
    private val unity = ObbRule.Sheet.fromFormats("unity", listOf("%s/main.%d.%s.obb"))

    private val obb by lazy { folder.newFolder("obb") }

    /** An expansion file as Unity writes it: an archive that holds the GUID of its build. [payload] sets the sizes of two builds apart. */
    private fun main(name: String, guid: String, payload: Int): Long {
        val file = File(obb, name)
        ZipOutputStream(file.outputStream()).use {
            it.putNextEntry(ZipEntry("assets/bin/Data/unity_obb_guid"))
            it.write(guid.toByteArray())
            it.putNextEntry(ZipEntry("assets/data"))
            it.write(ByteArray(payload) { index -> (index * 31 + index / 251).toByte() })
        }
        return file.length()
    }

    private val oldSize by lazy { main("sizing", OLD, 1_000).also { File(obb, "sizing").delete() } }
    private val newSize by lazy { main("sizing", NEW, 9_000).also { File(obb, "sizing").delete() } }

    private fun plan(name: String, size: Long) = listOf(ObbRule.PlanFile(name, size, null))

    /** What GamePort does at a look: the verdict on the folder, then the rule. The APK installed is the new one. */
    private fun look(plan: List<ObbRule.PlanFile>?): ObbRule.Outcome {
        val input = ObbRule.Input().sheet(unity).codes(120, 100).packages(pkg, emptyList()).plan(plan, "installed build")
            .sameBuild(ExpansionFiles.sameUnityBuild(obb, NEW, plan))
        return ExpansionFiles.applyRule(obb, input)
    }

    private fun sizes() = obb.listFiles()!!.filter { !it.name.startsWith(".") }.associate { it.name to it.length() }

    @Test
    fun `the plan of the build before never takes the name from the new main file`() {
        assertEquals(oldSize, main(previous, OLD, 1_000))
        assertEquals(newSize, main(current, NEW, 9_000))
        val outcome = look(plan(previous, oldSize))
        assertEquals("mismatch", outcome.decision.pairing)
        assertEquals(mapOf(previous to oldSize, current to newSize), sizes())
    }

    @Test
    fun `a new main file set aside by an old plan is brought back, and nothing is lost`() {
        main(current, OLD, 1_000)
        main(aside, NEW, 9_000)
        look(plan(current, newSize))
        assertEquals(mapOf(current to newSize, aside + ObbRule.ASIDE to oldSize), sizes())
        assertEquals(emptyList<ObbRule.Op>(), look(plan(current, newSize)).done)
    }

    @Test
    fun `a plan that names the depot's own main file brings the file set aside back too`() {
        main(current, OLD, 1_000)
        main(aside, NEW, 9_000)
        look(plan("Some Game.main.obb", newSize))
        assertEquals(newSize, sizes()[current])
    }

    @Test
    fun `an old plan changes nothing when the new main is the one set aside`() {
        main(current, OLD, 1_000)
        main(aside, NEW, 9_000)
        look(plan(previous, oldSize))
        assertEquals(mapOf(current to oldSize, aside to newSize), sizes())
    }

    @Test
    fun `without a record nothing moves, and the plan written by a later try repairs`() {
        main(current, OLD, 1_000)
        main(aside, NEW, 9_000)
        look(null)
        assertEquals(mapOf(current to oldSize, aside to newSize), sizes())
        look(plan(current, newSize))
        assertEquals(newSize, sizes()[current])
    }

    @Test
    fun `a raised version code still renames the main file of the build`() {
        main(previous, NEW, 9_000)
        look(plan(previous, newSize))
        assertEquals(mapOf(current to newSize), sizes())
    }

    @Test
    fun `an old file left aside does not hide the main file in place`() {
        main(current, NEW, 9_000)
        main(aside, OLD, 1_000)
        assertEquals(true, ExpansionFiles.sameUnityBuild(obb, NEW, plan(current, newSize)))
        assertEquals(true, ExpansionFiles.sameUnityBuild(obb, NEW, null))
    }

    @Test
    fun `a file set aside alone never says the files are of another build`() {
        main(aside, OLD, 1_000)
        assertEquals(null, ExpansionFiles.sameUnityBuild(obb, NEW, plan(current, newSize)))
    }

    @Test
    fun `asset packs do not count as the plan's main file`() {
        main(current, NEW, 9_000)
        assertEquals(true, ExpansionFiles.sameUnityBuild(obb, NEW, plan("pack.main.$pkg.obb", 5)))
    }

    private companion object {
        const val OLD = "0a1b2c3d-old"
        const val NEW = "4e5f6a7b-new"
    }
}
