package app.gameport.core.install

import app.gameport.hook.ObbRule
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExpansionFilesTest {
    @get:Rule val folder = TemporaryFolder()

    private val pkg = "com.example.game"

    private fun download(vararg files: String): File = folder.newFolder("download").also { root ->
        files.forEach { path -> File(root, path).apply { parentFile?.mkdirs(); writeText("data of $path") } }
    }

    private fun place(downloaded: File, target: File = File(folder.root, "obb/$pkg")) = ExpansionFiles.place(downloaded, target, pkg, skipped = "patched")

    private val unity = ObbRule.Sheet.fromFormats("unity", listOf("%s/main.%d.%s.obb", "%s/patch.%d.%s.obb"))
    private val redMatter = ObbRule.Sheet.fromFormats("unreal", listOf("main.%d.%s.obb", "patch.0.%s.obb", "overflow1.%s.obb"))
    private val mossII = ObbRule.Sheet.fromFormats("unreal", listOf("main.%d.%s.obb", "patch.%d.%s.obb", "overflow1.%d.%s.obb"))

    /** The rule's input for this game: what its engine opens, C and V0. */
    private fun rule(sheet: ObbRule.Sheet, installed: Long, original: Long) = ObbRule.Input().sheet(sheet).codes(installed, original).packages(pkg, emptyList())

    /** The names the rule gave, in the order it gave them. */
    private fun apply(dir: File, input: ObbRule.Input): List<String> = ExpansionFiles.applyRule(dir, input).done.map { it.to }

    @Test
    fun `a download that holds only the APK places nothing and does not create the folder`() {
        val target = File(folder.root, "obb/$pkg")
        assertEquals(emptyList<String>(), place(download("app.apk"), target))
        assertFalse(target.exists())
    }

    @Test
    fun `a file that cannot be placed is told with the reason, not passed off as nothing to place`() {
        // "obb" is a file, so the folder of the game cannot be made under it: every placement fails.
        File(folder.root, "obb").writeText("not a folder")
        val problems = mutableListOf<String>()
        val placed = ExpansionFiles.place(download("main.5.$pkg.obb"), File(folder.root, "obb/$pkg"), pkg, skipped = "patched", problems = problems)
        assertEquals(emptyList<String>(), placed)
        assertTrue(problems.toString(), problems.any { it.contains("cannot be created") })
        assertTrue(problems.toString(), problems.any { it.startsWith("main.5.$pkg.obb") })
    }

    @Test
    fun `an Unreal game whose engine opens main with the version code gets it under the code Android gives, raised or not`() {
        val dir = folder.newFolder("obb-unreal")
        File(dir, "main.964.$pkg.obb").writeText("data")
        assertEquals(listOf("main.1034.$pkg.obb"), apply(dir, rule(mossII, installed = 1034, original = 964)))
        assertEquals(listOf("main.1034.$pkg.obb"), dir.list()!!.toList())
    }
    @Test
    fun `a Unity game's file follows the patched version`() {
        val dir = folder.newFolder("obb-unity")
        File(dir, "main.964.$pkg.obb").writeText("data")
        assertEquals(listOf("main.1034.$pkg.obb"), apply(dir, rule(unity, installed = 1034, original = 964)))
    }
    @Test
    fun `a game whose original version code is not known is taken at the code it has`() {
        val dir = folder.newFolder("obb-unknown")
        File(dir, "main.1034.$pkg.obb").writeText("data")
        assertEquals(emptyList<String>(), apply(dir, rule(mossII, installed = 1034, original = -1)))
    }
    @Test
    fun `a file the depot publishes under a name of its own is placed, then named the way the engine looks for it`() {
        val downloaded = download("app.apk", "game_steamframe.main.obb")
        val target = File(folder.root, "obb/$pkg")
        val placement = ExpansionFiles.placeAndName(downloaded, target, pkg, "patched", rule(unity, 1129, 1129))
        assertEquals(listOf("game_steamframe.main.obb"), placement.placed)
        assertEquals(listOf("main.1129.$pkg.obb"), target.list()!!.toList())
        assertEquals("data of game_steamframe.main.obb", File(target, "main.1129.$pkg.obb").readText())
        // The rule run again changes nothing.
        assertEquals(emptyList<String>(), apply(target, rule(unity, 1129, 1129).plan(placement.plan, "stored")))
    }
    @Test
    fun `the patched APKs and what the downloader keeps are left alone`() {
        val downloaded = download("app.apk", "patched/app.apk", ".DepotDownloader/state")
        assertEquals(emptyList<String>(), place(downloaded))
        assertTrue(File(downloaded, "patched/app.apk").exists())
    }

    @Test
    fun `an expansion file is moved to the top of the folder`() {
        val downloaded = download("app.apk", "main.416.$pkg.obb")
        val target = File(folder.root, "obb/$pkg")
        assertEquals(listOf("main.416.$pkg.obb"), place(downloaded, target))
        assertEquals("data of main.416.$pkg.obb", File(target, "main.416.$pkg.obb").readText())
        assertFalse(File(downloaded, "main.416.$pkg.obb").exists())
    }

    @Test
    fun `data too large for the APK is placed under the name it was published with`() {
        val downloaded = download("app.apk", "main_assets_all.bundle")
        val target = File(folder.root, "obb/$pkg")
        assertEquals(listOf("main_assets_all.bundle"), place(downloaded, target))
        assertTrue(File(target, "main_assets_all.bundle").isFile)
    }

    @Test
    fun `the way to the folder spelled out by the depot is not repeated, and folders below it are kept`() {
        val downloaded = download("app.apk", "Android/obb/$pkg/a.bundle", "obb/b.bundle", "obb/aa/c.bundle", "other/d.bundle")
        val target = File(folder.root, "obb/$pkg")
        // The depot has an obb folder: what is outside it is not for the device.
        assertEquals(setOf("a.bundle", "b.bundle", "aa/c.bundle"), place(downloaded, target).toSet())
        assertTrue(File(target, "aa/c.bundle").isFile)
        assertFalse(File(target, "other").exists())
    }

    @Test
    fun `folders below the top are kept when the depot has no obb folder`() {
        val downloaded = download("app.apk", "data/aa/c.bundle", "top.bundle")
        val target = File(folder.root, "obb/$pkg")
        assertEquals(setOf("data/aa/c.bundle", "top.bundle"), place(downloaded, target).toSet())
    }

    @Test
    fun `a file already there is replaced`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        File(target, "main_assets_all.bundle").writeText("old")
        place(download("main_assets_all.bundle"), target)
        assertEquals("data of main_assets_all.bundle", File(target, "main_assets_all.bundle").readText())
    }

    @Test
    fun `an update replaces the expansion files of the old version, whatever they were renamed to, once the new one is in place`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        File(target, "main.130.$pkg.obb").writeText("old, renamed to follow the patched version")
        File(target, "patch.130.$pkg.obb").writeText("old patch")
        val downloaded = download("app.apk", "main.120.$pkg.obb")
        val placement = ExpansionFiles.placeAndName(downloaded, target, pkg, "patched", rule(unity, installed = 130, original = 120))
        assertEquals(listOf("main.120.$pkg.obb"), placement.placed)
        // The new file follows the patched version and is the one the game finds; the old one went only once the new one was in place.
        assertEquals("data of main.120.$pkg.obb", File(target, "main.130.$pkg.obb").readText())
        assertFalse(File(target, "main.120.$pkg.obb").exists())
        assertFalse(File(target, "main.130.$pkg.obb" + ObbRule.ASIDE).exists())
        // The patch the new download does not bring is not its to remove.
        assertTrue(File(target, "patch.130.$pkg.obb").exists())
    }

    @Test
    fun `an update of the same size is told apart by what was just placed, never by the size alone`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        File(target, "main.130.$pkg.obb").apply { writeText("old build"); setLastModified(1_000_000L) }
        val downloaded = download("app.apk", "main.120.$pkg.obb")
        File(downloaded, "main.120.$pkg.obb").writeText("new build")
        ExpansionFiles.placeAndName(downloaded, target, pkg, "patched", rule(unity, installed = 130, original = 120))
        assertEquals("new build", File(target, "main.130.$pkg.obb").readText())
        assertEquals(listOf("main.130.$pkg.obb"), target.list()!!.toList())
    }
    @Test
    fun `files follow the version of the APK installed and are not renamed over another`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        File(target, "main.110.$pkg.obb").writeText("main")
        File(target, "chunk.1.$pkg.obb").writeText("chunk")
        File(target, "patch.140.$pkg.obb").writeText("already there")
        File(target, "patch.120.$pkg.obb").writeText("other")
        assertEquals(listOf("main.140.$pkg.obb"), apply(target, rule(unity, 140, 110)))
        assertTrue(File(target, "chunk.1.$pkg.obb").exists())
        assertEquals("already there", File(target, "patch.140.$pkg.obb").readText())
        assertTrue(File(target, "patch.120.$pkg.obb").exists())
        assertEquals(emptyList<String>(), apply(File(folder.root, "nowhere"), rule(unity, 140, 110)))
    }
    @Test
    fun `a depot with an obb folder only has that folder placed, not the unpacked APK or the debug files`() {
        val downloaded = download(
            "app.apk", "AndroidManifest.xml", "res/layout.xml", "Game_BackUpThisFolder/symbols.bin",
            "obb/assets/level1.bundle", "obb/main.416.$pkg.obb",
        )
        val target = File(folder.root, "obb/$pkg")
        assertEquals(setOf("assets/level1.bundle", "main.416.$pkg.obb"), place(downloaded, target).toSet())
        assertFalse(File(target, "AndroidManifest.xml").exists())
        assertFalse(File(target, "res").exists())
        assertFalse(File(target, "Game_BackUpThisFolder").exists())
    }

    @Test
    fun `a depot with no obb folder still has everything but its APK placed`() {
        val downloaded = download("app.apk", "main_assets_all.bundle", "data/level.bin")
        val target = File(folder.root, "obb/$pkg")
        assertEquals(setOf("main_assets_all.bundle", "data/level.bin"), place(downloaded, target).toSet())
    }

    @Test
    fun `a placed file is readable by all, for the game that is not its owner`() {
        val downloaded = download("app.apk", "obb/assets/level1.bundle", "obb/main.416.$pkg.obb")
        // What the downloader leaves: a file only its owner and group can read.
        File(downloaded, "obb/assets/level1.bundle").setReadable(false, false)
        File(downloaded, "obb/assets/level1.bundle").setReadable(true, true)
        val target = File(folder.root, "obb/$pkg")
        place(downloaded, target)
        assertTrue(File(target, "assets/level1.bundle").canRead())
        // Readable by others too: checked through the POSIX permissions where the platform has them.
        val permissions = java.nio.file.Files.getPosixFilePermissions(File(target, "assets/level1.bundle").toPath())
        assertTrue(java.nio.file.attribute.PosixFilePermission.OTHERS_READ in permissions)
        assertTrue(java.nio.file.attribute.PosixFilePermission.OTHERS_READ in java.nio.file.Files.getPosixFilePermissions(File(target, "main.416.$pkg.obb").toPath()))
    }

    @Test
    fun `outside a placement nothing is deleted, not even a copy under an old name`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        File(target, "main.110.$pkg.obb").writeText("same")
        File(target, "main.140.$pkg.obb").writeText("same")
        assertEquals(emptyList<String>(), apply(target, rule(unity, 140, 110)))
        assertTrue(File(target, "main.110.$pkg.obb").exists())
        assertTrue(File(target, "main.140.$pkg.obb").exists())
    }
    @Test
    fun `Moss II raised by an older GamePort gets main and patch under the raised code, once`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        File(target, "main.75.$pkg.obb").writeText("main")
        File(target, "patch.75.$pkg.obb").writeText("patch")
        assertEquals(listOf("main.80.$pkg.obb", "patch.80.$pkg.obb"), apply(target, rule(mossII, installed = 80, original = 75)))
        assertEquals("patch", File(target, "patch.80.$pkg.obb").readText())
        // Run again, nothing is left to do.
        assertEquals(emptyList<String>(), apply(target, rule(mossII, installed = 80, original = 75)))
    }
    @Test
    fun `Red Matter 2 gets patch 0 back from a patch an older rule numbered, and keeps its overflow without a number`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        File(target, "main.75.$pkg.obb").writeText("main")
        File(target, "overflow1.$pkg.obb").writeText("overflow")
        File(target, "patch.75.$pkg.obb").writeText("patch")
        assertEquals(listOf("patch.0.$pkg.obb"), apply(target, rule(redMatter, installed = 75, original = 75)))
        assertEquals("patch", File(target, "patch.0.$pkg.obb").readText())
        assertTrue(File(target, "overflow1.$pkg.obb").exists())
        assertEquals(emptyList<String>(), apply(target, rule(redMatter, installed = 75, original = 75)))
    }
    @Test
    fun `a game that has the file its engine opens already is left as it is, and nothing is overwritten`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        File(target, "main.75.$pkg.obb").writeText("main")
        File(target, "patch.0.$pkg.obb").writeText("the game's")
        File(target, "patch.75.$pkg.obb").writeText("other")
        assertEquals(emptyList<String>(), apply(target, rule(redMatter, installed = 75, original = 75)))
        assertEquals("the game's", File(target, "patch.0.$pkg.obb").readText())
        assertEquals("other", File(target, "patch.75.$pkg.obb").readText())
    }
    @Test
    fun `a Unity game keeps its patch under the version code it has`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        File(target, "main.75.$pkg.obb").writeText("main")
        File(target, "patch.75.$pkg.obb").writeText("patch")
        assertEquals(emptyList<String>(), apply(target, rule(unity, installed = 75, original = 75)))
        assertTrue(File(target, "patch.75.$pkg.obb").exists())
        assertFalse(File(target, "patch.0.$pkg.obb").exists())
    }
    @Test
    fun `files placed before they were opened to all are opened when the rule runs`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        val file = File(target, "assets/a.bundle").apply { parentFile.mkdirs(); writeText("x"); setReadable(false, false); setReadable(true, true) }
        ExpansionFiles.applyRule(target, rule(unity, 140, 140))
        assertTrue(java.nio.file.attribute.PosixFilePermission.OTHERS_READ in java.nio.file.Files.getPosixFilePermissions(file.toPath()))
    }
    @Test
    fun `the size to place is what the expansion files weigh, the APK and the patched folder left out`() {
        val root = download("app.apk", "patched/app.apk", "obb/main.5.$pkg.obb", "obb/patch.5.$pkg.obb")
        val expected = File(root, "obb/main.5.$pkg.obb").length() + File(root, "obb/patch.5.$pkg.obb").length()
        assertEquals(expected, ExpansionFiles.bytesToPlace(root, pkg, skipped = "patched"))
    }

    @Test
    fun `a download with only the APK has no expansion to count`() {
        assertEquals(0L, ExpansionFiles.bytesToPlace(download("app.apk"), pkg, skipped = "patched"))
    }

    @Test
    fun `the size is the same before and after the files are placed only if it is read before`() {
        val root = download("obb/main.5.$pkg.obb")
        val before = ExpansionFiles.bytesToPlace(root, pkg, skipped = "patched")
        place(root)
        assertTrue(before > 0)
        assertEquals("after the files moved, the download holds nothing to count", 0L, ExpansionFiles.bytesToPlace(root, pkg, skipped = "patched"))
    }

    @Test
    fun `an extra content added to a game keeps the game's own expansion files, and its paths are told for taking it off`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        File(target, "main.5.$pkg.obb").writeText("the game's own")
        val placed = ExpansionFiles.place(download("obb/main.9.$pkg.obb", "obb/Content/puzzle.pak"), target, pkg, skipped = "patched", replaceOlder = false)
        assertEquals(setOf("main.9.$pkg.obb", "Content/puzzle.pak"), placed.toSet())
        // The older main file is not taken for superseded: the extra content does not stand for the game's.
        assertTrue(File(target, "main.5.$pkg.obb").exists())
        assertTrue(placed.all { File(target, it).isFile })
    }

    /** What the game needs from a folder it did not make: to read it and to enter it. */
    private fun others(file: File): Set<java.nio.file.attribute.PosixFilePermission> =
        java.nio.file.Files.getPosixFilePermissions(file.toPath()).filter { it.name.startsWith("OTHERS") }.toSet()

    private val read = java.nio.file.attribute.PosixFilePermission.OTHERS_READ
    private val enter = java.nio.file.attribute.PosixFilePermission.OTHERS_EXECUTE

    private fun shut(file: File) = java.nio.file.Files.setPosixFilePermissions(file.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString(if (file.isDirectory) "rwxrwx---" else "rw-rw----"))

    @Test
    fun `a folder GamePort made for the expansion is open to the game, not only the files in it`() {
        val target = File(folder.root, "obb/$pkg")
        place(download("main.9.$pkg.obb", "assets/dependencies.bundle", "assets/deep/vr.bundle"), target)

        assertTrue(enter in others(File(target, "assets")) && read in others(File(target, "assets")))
        assertTrue(enter in others(File(target, "assets/deep")))
        assertTrue(read in others(File(target, "assets/deep/vr.bundle")))
    }

    @Test
    fun `a folder that was made shut is opened, deep ones included, and the game's own folder is left alone`() {
        val target = File(folder.root, "obb/$pkg").apply { mkdirs() }
        val deep = File(target, "assets/deep").apply { mkdirs() }
        val file = File(deep, "vr.bundle").apply { writeText("x") }
        listOf(File(target, "assets"), deep, file).forEach(::shut)
        shut(target)

        ExpansionFiles.openToAll(target)

        assertTrue(enter in others(File(target, "assets")) && read in others(File(target, "assets")))
        assertTrue(enter in others(deep) && read in others(deep))
        assertTrue(read in others(file))
        assertEquals("the folder the system made for the game keeps its mode", emptySet<java.nio.file.attribute.PosixFilePermission>(), others(target))
    }

    @Test
    fun `opening what is already open changes nothing and does not fail on a missing folder`() {
        val target = File(folder.root, "obb/$pkg")
        ExpansionFiles.openToAll(target)
        place(download("assets/a.bundle"), target)
        val before = others(File(target, "assets"))

        ExpansionFiles.openToAll(target)

        assertEquals(before, others(File(target, "assets")))
    }

    @Test
    fun `a plan read from a depot's list takes exactly what a download of it places`() {
        val pkg = "com.PineStudio.EscapeSimulator"
        val depot = listOf(
            "AndroidManifest.xml", "classes.dex", "DebugProbesKt.bin", "resources.arsc", "res/layout/a.xml", "META-INF/CERT.SF", "lib/arm64-v8a/libunity.so", "kotlin/x.kotlin_builtins",
            "EscapeSimulator_BackUpThisFolder_ButDontShipItWithYourGame/Managed/Adventure1.dll", "game.apk", "._game.apk",
            "obb/main.38841.$pkg.obb", "obb/assets/adventure1.bundle", "obb\\assets\\adventure2.bundle",
        )
        val plan = ExpansionFiles.planFromDepot(depot.mapIndexed { i, path -> ObbRule.PlanFile(path, 10L + i, null) }, pkg)
        assertEquals(listOf("main.38841.$pkg.obb", "assets/adventure1.bundle", "assets/adventure2.bundle"), plan.map { it.name })
        // The same depot downloaded and planned before its files move: the same names and sizes.
        val root = folder.newFolder("depot")
        depot.forEachIndexed { i, path -> File(root, path.replace('\\', '/')).apply { parentFile?.mkdirs(); writeBytes(ByteArray(10 + i)) } }
        val fromDisk = ExpansionFiles.planOf(root, pkg, "patched").map { it.name to it.size }.sortedBy { it.first }
        assertEquals(fromDisk, plan.map { it.name to it.size }.sortedBy { it.first })
    }

    @Test
    fun `a depot without an obb folder is planned like its download, pieces of content kept`() {
        val chunk = listOf(ObbRule.Chunk(0, 4, 9))
        val plan = ExpansionFiles.planFromDepot(listOf(ObbRule.PlanFile("game.apk", 5, null), ObbRule.PlanFile("main_assets_all.bundle", 7, chunk), ObbRule.PlanFile("__MACOSX/x", 1, null)), pkg)
        assertEquals(listOf("main_assets_all.bundle"), plan.map { it.name })
        assertEquals(chunk.single().adler, plan.single().chunks.single().adler)
    }
}
