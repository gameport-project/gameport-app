package app.gameport.core.install

import app.gameport.hook.ObbRule
import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The table of cases the hook's tests run (hook/src/test/resources/obb-cases.txt), run here through GamePort's own folder code on real files: GamePort and the hook in
 * the game are held to the same decisions and reach the same folder.
 */
class ExpansionFilesRuleTableTest {
    @get:Rule val folder = TemporaryFolder()

    private class Case(val name: String) {
        var engine = "other"
        val formats = mutableListOf<String>()
        var c = 0L
        var v0 = 0L
        var packageName = ""
        val others = mutableListOf<String>()
        var plan: MutableList<ObbRule.PlanFile>? = null
        val files = sortedMapOf<String, Long>()
        var apkSizes: MutableSet<Long>? = null
        var sameBuild: Boolean? = null
        var cleanup = false
        val expect = mutableListOf<String>()
        val missing = mutableListOf<String>()
        var after: MutableMap<String, Long>? = null
    }

    private fun read(): List<Case> {
        val table = File("../../hook/src/test/resources/obb-cases.txt")
        val cases = mutableListOf<Case>()
        var current: Case? = null
        for (raw in table.readLines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val word = line.substringBefore(' ')
            val rest = line.substringAfter(' ', "")
            val sizeAndName = { rest.substringBefore(' ').toLong() to rest.substringAfter(' ') }
            when (word) {
                "case" -> current = Case(rest)
                "end" -> { cases += current!!; current = null }
                "engine" -> current!!.engine = rest
                "format" -> current!!.formats += rest
                "codes" -> { current!!.c = rest.split(' ')[0].toLong(); current.v0 = rest.split(' ')[1].toLong() }
                "package" -> { val parts = rest.split(' '); current!!.packageName = parts[0]; current.others += parts.drop(1) }
                "plan" -> { val (size, name) = sizeAndName(); (current!!.plan ?: mutableListOf<ObbRule.PlanFile>().also { current.plan = it }) += ObbRule.PlanFile(name, size, null) }
                "folder" -> { val (size, name) = sizeAndName(); current!!.files[name] = size }
                "after" -> { val (size, name) = sizeAndName(); (current!!.after ?: sortedMapOf<String, Long>().also { current.after = it })[name] = size }
                "apksizes" -> current!!.apkSizes = rest.split(' ').map { it.toLong() }.toMutableSet()
                "samebuild" -> current!!.sameBuild = rest.toBoolean()
                "cleanup" -> current!!.cleanup = true
                "expect" -> current!!.expect += rest
                "missing" -> current!!.missing += rest
                else -> error("unknown line: $line")
            }
        }
        return cases
    }

    /** A file of [size] bytes, sparse: the sizes of the table are what count. */
    private fun write(file: File, size: Long) {
        file.parentFile.mkdirs()
        RandomAccessFile(file, "rw").use { it.setLength(size) }
    }

    private fun listing(dir: File): Map<String, Long> =
        dir.walkTopDown().filter { it.isFile && !it.name.startsWith(".") }.associate { it.relativeTo(dir).invariantSeparatorsPath to it.length() }.toSortedMap()

    @Test
    fun `every case of the shared table holds in GamePort's folder code`() {
        val cases = read()
        assertTrue(cases.size >= 10)
        for ((index, k) in cases.withIndex()) {
            val dir = folder.newFolder("case$index")
            k.files.forEach { (name, size) -> write(File(dir, name), size) }
            val input = ObbRule.Input()
                .sheet(ObbRule.Sheet.fromFormats(k.engine, k.formats))
                .plan(k.plan, if (k.plan == null) null else "stored")
                .codes(k.c, k.v0)
                .packages(k.packageName, k.others)
                .apkSizes(k.apkSizes)
                .sameBuild(k.sameBuild)
                .cleanup(k.cleanup)
            val outcome = ExpansionFiles.applyRule(dir, input)
            val done = outcome.decision.ops.filter { it.type != ObbRule.OpType.DELETE }.map { "${it.type} ${it.from} -> ${it.to}" } +
                outcome.deletions.map { "${it.type} ${it.from}" }
            assertEquals(k.name + "\n" + outcome.journal, k.expect, done)
            assertEquals(k.name, k.missing.toSet(), outcome.decision.missing.map { it.name }.toSet())
            k.after?.let { assertEquals(k.name, it, listing(dir)) }
            // The lock is gone after the run.
            assertTrue(k.name, !File(dir, ObbRule.LOCK).exists())
        }
    }
}
