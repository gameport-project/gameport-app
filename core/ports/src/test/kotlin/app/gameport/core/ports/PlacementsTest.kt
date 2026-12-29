package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlacementsTest {
    @get:Rule val temp = TemporaryFolder()

    private class Cut : Exception()

    private lateinit var journal: PlacementJournal
    private lateinit var port: File
    private val recorded = mutableMapOf<String, List<Pair<String, Long>>>()
    private var free = Long.MAX_VALUE
    private val source = DataSource("base", "steam", include = listOf("base/*.pk4"), keyFiles = listOf("base/pak000.pk4"))
    private val names = listOf("base/pak000.pk4", "base/pak001.pk4", "base/pak002.pk4")

    @Before
    fun setUp() {
        journal = PlacementJournal(File(temp.root, "journal"))
        port = File(temp.root, "storage/Doom3Quest")
    }

    private fun placer() = PortPlacer(journal, room = { free }) { placement, _, files -> recorded[placement.sourceId] = files }

    private fun import(folder: File, expected: Map<String, Set<Long>>? = null, from: DataSource = source, check: () -> Unit = {}) =
        ManualImport(journal, placer(), room = { free }).run("doom", from, folder, port, expected, margin = 0L, check = check)

    private fun game(path: String, files: List<String> = names): File = File(temp.root, path).also { root ->
        files.forEach { File(root, it).apply { parentFile?.mkdirs(); writeText("data of $it") } }
    }

    private fun contents(folder: File) = folder.walkTopDown().filter { it.isFile }.associate { it.relativeTo(folder).path to it.readText() }

    /** Lets [files] files through, then cuts. */
    private fun cutAfter(files: Int): () -> Unit {
        var left = files
        return { if (left-- <= 0) throw Cut() }
    }

    private fun staged() = game("staged").let { from ->
        Placement("doom", "base", from.path, manual = false, FilePlacement.plan(from, port, source.include).map { PlannedFile(it.source, it.path, it.size) }, mapOf(1 to 2L))
    }

    @Test
    fun `the player's copy is copied and stays as it was`() {
        val mine = game("storage/Games/Doom 3")
        val before = contents(mine)
        assertNull(import(mine))
        assertEquals(before, contents(mine))
        assertEquals(before, contents(port))
        assertEquals(names.toSet(), recorded.getValue("base").map { it.first }.toSet())
        assertFalse(journal.isUnfinished("doom", "base"))
    }

    @Test
    fun `the folder the port reads is only written down, by whichever name it is chosen`() {
        game("storage/Doom3Quest")
        val before = contents(port)
        for (chosen in listOf(port, File(port, "base"), File(port, "../Doom3Quest"), port.parentFile!!)) {
            recorded.clear()
            assertNull(import(chosen))
            assertEquals(before, contents(port))
            assertEquals(3, recorded.getValue("base").size)
        }
    }

    @Test
    fun `a link to the folder the port reads is that folder`() {
        game("storage/Doom3Quest")
        val link = File(temp.root, "link").also { java.nio.file.Files.createSymbolicLink(it.toPath(), port.toPath()) }
        val before = contents(port)
        assertNull(import(link))
        assertEquals(before, contents(port))
    }

    @Test
    fun `a file is never removed to be replaced by itself`() {
        game("storage/Doom3Quest")
        val before = contents(port)
        for (move in listOf(true, false)) FilePlacement.put(FilePlacement.plan(port, port, emptyList()), port, port, move)
        assertEquals(before, contents(port))
    }

    @Test
    fun `folders one inside the other are refused when a copy would write over what it reads`() {
        val named = source.copy(include = listOf("base/**"), keyFiles = emptyList())
        val mine = game("game", listOf("base/a.pk4", "base/b.pk4", "base/base/a.pk4"))
        port = File(mine, "base")
        val before = contents(mine)
        assertEquals(PortError.MANUAL_OVERLAP, import(mine, from = named))
        assertEquals(before, contents(mine))
        assertFalse(journal.isUnfinished("doom", "base"))
    }

    @Test
    fun `a copy kept inside the folder the port reads is copied and left there`() {
        val mine = game("storage/Doom3Quest/backup")
        val before = contents(mine)
        assertNull(import(mine))
        assertEquals(before, contents(mine))
        assertEquals("data of base/pak001.pk4", File(port, "base/pak001.pk4").readText())
    }

    @Test
    fun `without the room nothing is written, and what is replaced is counted`() {
        val mine = game("storage/Games/Doom 3")
        free = 10
        assertEquals(PortError.NOT_ENOUGH_SPACE, import(mine))
        assertFalse(File(port, "base").exists())
        assertFalse(journal.isUnfinished("doom", "base"))
        free = Long.MAX_VALUE
        assertNull(import(mine))
        // All there already: only the largest file is there twice, for a moment.
        val items = FilePlacement.plan(mine, port, source.include)
        assertEquals(FilePlacement.largest(items), FilePlacement.roomToCopy(items, port))
    }

    @Test
    fun `a download cut off while it is placed is not whole, and is gone on with`() {
        val placement = staged()
        val placer = placer()
        placer.begin(placement)
        assertThrows(Cut::class.java) { placer.carryOut(placement, port, cutAfter(2)) }
        assertEquals(2, contents(port).size)
        assertTrue("whatever the folder looks like", journal.isUnfinished("doom", "base"))
        assertTrue(recorded.isEmpty())

        // GamePort opened again: what it wrote down is all it has.
        val kept = PlacementJournal(File(temp.root, "journal")).all().single()
        assertEquals(placement, kept)
        assertTrue(placer().resume(kept, port))
        assertEquals(names.toSet(), contents(port).keys)
        assertEquals(3, recorded.getValue("base").size)
        assertFalse(journal.isUnfinished("doom", "base"))
    }

    @Test
    fun `a placement cut off after its last file is ended too`() {
        val placement = staged()
        placer().begin(placement)
        FilePlacement.put(FilePlacement.plan(File(placement.from), port, source.include), File(placement.from), port, move = true)
        assertTrue(placer().resume(placement, port))
        assertFalse(journal.isUnfinished("doom", "base"))
    }

    @Test
    fun `a file that is nowhere, or not whole, means a new download and the game stays not whole`() {
        val placement = staged()
        placer().begin(placement)
        File(placement.from, names[1]).writeText("cut")
        assertFalse(placer().resume(placement, port))
        File(placement.from, names[1]).delete()
        assertFalse(placer().resume(placement, port))
        assertTrue(journal.isUnfinished("doom", "base"))
        assertTrue("what is left of the download is still there", File(placement.from, names[0]).isFile)
    }

    @Test
    fun `a copy cut off in the middle of a file never shows it under its name`() {
        val mine = game("storage/Games/Doom 3")
        assertThrows(Cut::class.java) { import(mine, check = cutAfter(1)) }
        assertTrue(contents(port).isEmpty())
        assertEquals(3, contents(mine).size)
        val kept = journal.get("doom", "base")!!
        // Stopped dead, the temporary file stays: it is not a file of the game, and goes when the copy goes on.
        File(port, "base").mkdirs()
        File(port, "base/pak001.pk4.gpart").writeText("half")
        assertFalse(FilePlacement.planInPlace(port, listOf("base/**")).any { it.path.endsWith(".gpart") })
        assertTrue(placer().resume(kept, port))
        assertEquals(contents(mine), contents(port))
    }

    @Test
    fun `an error while placing is thrown to the job of the port, with the game still not whole`() {
        val mine = game("storage/Games/Doom 3")
        // Something that is not a file has the name of one.
        File(port, "base/pak001.pk4/x").mkdirs()
        assertThrows(java.io.IOException::class.java) { import(mine) }
        assertTrue(journal.isUnfinished("doom", "base"))
        assertEquals(3, contents(mine).size)
    }

    @Test
    fun `the folder of a game that was being placed is not taken for a game without proof`() {
        game("storage/Doom3Quest", names.take(2))
        journal.write(Placement("doom", "base", "gone", manual = false, resumable = false))
        assertEquals(PortError.MANUAL_INCOMPLETE, import(port))
        val steam = names.associateWith { setOf("data of $it".length.toLong()) }
        assertEquals(PortError.MANUAL_INCOMPLETE, import(port, steam))
        game("storage/Doom3Quest")
        assertNull(import(port, steam))
        assertFalse(journal.isUnfinished("doom", "base"))
    }

    @Test
    fun `a folder the port reads under another name is found in place, the one of another game is left out`() {
        val portal = DataSource("portal2", "steam", include = listOf("portal2/**", "platform/**"), rename = mapOf("platform" to "portal2_platform"), keyFiles = listOf("platform/a.txt"))
        game("storage/Doom3Quest", listOf("portal2/p.vpk", "portal2_platform/a.txt", "platform/half-life.txt"))
        val before = contents(port)
        assertNull(import(port, from = portal))
        assertEquals(setOf("portal2/p.vpk", "portal2_platform/a.txt"), recorded.getValue("portal2").map { it.first }.toSet())
        assertEquals(before, contents(port))
    }

    private fun cutByEarlier(staged: File, from: DataSource = source, verified: Boolean = true, fetched: Boolean = false, staging: Boolean = false) =
        PortInstaller.cutByEarlier(verified, fetched, staging, staged, port, from)

    @Test
    fun `a placement cut off by an earlier GamePort is told by what is left in the downloads`() {
        game("storage/Doom3Quest", names.take(1))
        val staged = game("staged", names.drop(1))
        assertTrue(cutByEarlier(staged))
        assertFalse("a download of this GamePort, going on", cutByEarlier(staged, staging = true))
        assertFalse("an update of a game that is whole", cutByEarlier(staged, fetched = true))
        assertFalse("not in the folder of the port", cutByEarlier(staged, verified = false))
        assertFalse("nothing left of a download", cutByEarlier(File(temp.root, "none")))
    }

    @Test
    fun `a placement cut off in the middle of a file is told too`() {
        game("storage/Doom3Quest", names.take(1))
        val staged = game("staged", names.drop(1))
        val half = File(port, names[1])
        half.writeText("data of")
        assertTrue(cutByEarlier(staged))
        half.writeText("mine")
        assertFalse("a smaller file, but not the beginning of this one", cutByEarlier(staged))
        half.writeText("")
        assertFalse("an empty file tells nothing", cutByEarlier(staged))
        half.writeText("data of")
        File(port, names[2]).writeText("data of")
        assertFalse("files are placed one at a time", cutByEarlier(staged))
    }

    @Test
    fun `a game copied by hand while a download was left unfinished is left alone`() {
        val mine = game("storage/Doom3Quest")
        val before = contents(mine)
        assertFalse("the same files", cutByEarlier(game("all")))
        assertFalse("part of them", cutByEarlier(game("part", names.drop(2))))
        File(mine, names[2]).writeText("a longer file of the player's own")
        assertFalse("a file of the player's own", cutByEarlier(game("part", names.drop(2))))
        File(mine, names[2]).writeText("own")
        assertFalse("a smaller one", cutByEarlier(game("part", names.drop(2))))
        assertFalse("with one more file on Steam", cutByEarlier(game("more", names + "base/pak003.pk4")))
        assertEquals(before.keys, contents(mine).keys)
    }

    @Test
    fun `a folder the port reads under another name is looked for under that name`() {
        val portal = DataSource("portal2", "steam", include = listOf("portal2/**", "platform/**"), rename = mapOf("platform" to "portal2_platform"))
        game("storage/Doom3Quest", listOf("portal2/p.vpk"))
        val staged = game("staged", listOf("platform/a.txt"))
        assertTrue(cutByEarlier(staged, portal))
        game("storage/Doom3Quest", listOf("platform/a.txt"))
        assertTrue("the one of another game", cutByEarlier(staged, portal))
        game("storage/Doom3Quest", listOf("portal2_platform/a.txt"))
        assertFalse(cutByEarlier(staged, portal))
    }

    @Test
    fun `a note that cannot be read still says the game is not whole`() {
        journal.write(staged())
        File(temp.root, "journal/doom.base.json").writeText("{")
        assertTrue(journal.isUnfinished("doom", "base"))
        assertFalse(journal.get("doom", "base")!!.resumable)
    }

    @Test
    fun `a second game asked for during the first install keeps the app of the port in the request`() {
        val first = PortDataStore.Pending("sourcevr", "meta", setOf("hl2"), filesOnly = false)
        val both = first.with(PortDataStore.Pending("sourcevr", "meta", setOf("portal"), filesOnly = true))
        assertFalse(both.filesOnly)
        assertEquals(setOf("hl2", "portal"), both.chosen)
    }

    private val quake2 = DataSource("steam", "steam", include = listOf("baseq2/*.pak"), rename = mapOf("baseq2" to ""), keyFiles = listOf("baseq2/pak0.pak"))

    @Test
    fun `files that change place are gone on with after a cut, without a copy`() {
        File(port, "baseq2").mkdirs()
        listOf("pak0", "pak1", "pak2").forEach { File(port, "baseq2/$it.pak").writeText("data of $it") }
        File(port, "pak0.pak").writeText("demo")
        val items = FilePlacement.misplaced(port, quake2, listOf(app.gameport.core.catalog.VerifyFile("pak0.pak", listOf(4L))))
        val placement = Placement("quake2", "steam", port.path, manual = false, items.map { PlannedFile(it.source, it.path, it.size) }, moved = true)
        val placer = placer()
        placer.begin(placement)
        assertThrows(Cut::class.java) { placer.carryOut(placement, port, cutAfter(1)) }
        assertTrue(journal.isUnfinished("quake2", "steam"))
        val left = journal.get("quake2", "steam")!!
        assertTrue(left.moved && left.resumable)
        assertTrue(placer.resume(left, port))
        assertFalse(journal.isUnfinished("quake2", "steam"))
        assertEquals(listOf("pak0", "pak1", "pak2").associate { "$it.pak" to "data of $it" }, contents(port))
        assertEquals(3, recorded.getValue("steam").size)
    }

    @Test
    fun `the player's copy of a game with a dropped folder goes where the port reads, over its demo`() {
        val mine = game("storage/Games/Quake 2", listOf("baseq2/pak0.pak", "baseq2/pak1.pak"))
        port.mkdirs()
        File(port, "pak0.pak").writeText("demo")
        val demos = listOf(app.gameport.core.catalog.VerifyFile("pak0.pak", listOf(4L)))
        assertNull(ManualImport(journal, placer(), room = { free }).run("quake2", quake2, mine, port, null, margin = 0L, demos = demos))
        assertEquals(mapOf("pak0.pak" to "data of baseq2/pak0.pak", "pak1.pak" to "data of baseq2/pak1.pak"), contents(port))
    }

    @Test
    fun `the demo the port wrote is not taken for a copy of the game`() {
        port.mkdirs()
        File(port, "pak0.pak").writeText("demo")
        assertEquals(PortError.MANUAL_INCOMPLETE, ManualImport(journal, placer(), room = { free }).run("quake2", quake2, port, port, null, margin = 0L, demos = listOf(app.gameport.core.catalog.VerifyFile("PAK0.PAK", listOf(4L)))))
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun `an id that is not one never becomes the name of a note`() {
        for ((id, source) in listOf("../x" to "base", "doom" to "../../x", "doom" to "a.b", "" to "base")) assertThrows(IllegalArgumentException::class.java) { journal.isUnfinished(id, source) }
        File(temp.root, "journal").mkdirs()
        File(temp.root, "journal/a.b.c.json").writeText("{}")
        assertEquals("a note of something else is left out", emptyList<Placement>(), journal.all())
    }
}
