package app.gameport.core.install

import app.gameport.hook.ObbRule
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlacementPlanTest {
    @get:Rule val folder = TemporaryFolder()

    private val name = "com.example.game"

    private fun plan(directory: File) = ExpansionFiles.planOf(directory, name, "patched")

    @Test
    fun `a placement cut short and gone on with keeps the whole list`() {
        val download = folder.newFolder("download")
        File(download, "obb").mkdirs()
        File(download, "obb/a.bundle").writeText("123")
        File(download, "obb/b.bundle").writeText("12345")
        val whole = plan(download)
        assertEquals(2, whole.size)
        PlacementPlan.write(download, whole)
        // One file has moved when GamePort is stopped.
        assertTrue(File(download, "obb/a.bundle").delete())
        assertEquals(1, plan(download).size)
        assertEquals(whole.map { it.name to it.size }, PlacementPlan.read(download)?.map { it.name to it.size })
        assertEquals(8L, PlacementPlan.read(download)?.sumOf { it.size })
    }

    @Test
    fun `the list is not a file of the game, and a new download forgets it`() {
        val download = folder.newFolder("download")
        assertNull(PlacementPlan.read(download))
        PlacementPlan.write(download, listOf(ObbRule.PlanFile("a.bundle", 3L, null)))
        assertTrue(plan(download).isEmpty())
        assertEquals(0L, ExpansionFiles.bytesToPlace(download, name, "patched"))
        PlacementPlan.forget(download)
        assertNull(PlacementPlan.read(download))
    }

    @Test
    fun `a list that cannot be read whole is not used`() {
        val download = folder.newFolder("download")
        File(download, ".gameport-plan").writeText("3\ta.bundle\t\nnot a line")
        assertNull(PlacementPlan.read(download))
    }
}
