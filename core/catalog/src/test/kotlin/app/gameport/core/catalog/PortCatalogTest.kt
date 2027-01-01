package app.gameport.core.catalog

import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PortCatalogTest {
    @get:Rule val temp = TemporaryFolder()

    /** A catalog: the text of each file by its path. */
    private class Published(ports: Map<String, String>, extra: String = "") {
        val index = """{"schemaVersion":1,"ports":[""" + ports.entries.joinToString(",") { (id, text) ->
            """{"id":"$id","path":"ports/$id/port.json","revision":1,"sha256":"${CatalogLoader.sha256(text.encodeToByteArray())}"}"""
        } + extra + "]}"
        val files = ports.entries.associate { "ports/${it.key}/port.json" to it.value }.toMutableMap().also { it["index.json"] = index }
    }

    /** What the catalog is published at. */
    private class Net(var published: Published?) : CatalogTransport {
        val asked = mutableListOf<String>()
        val broken = mutableMapOf<String, CatalogAnswer>()

        override suspend fun get(path: String, etag: String?): CatalogAnswer {
            synchronized(asked) { asked += path.removePrefix("v1/vr-ports/") }
            val name = path.removePrefix("v1/vr-ports/")
            broken[name]?.let { return it }
            val text = (published ?: return CatalogAnswer.Unavailable).files[name] ?: return CatalogAnswer.Missing
            val tag = CatalogLoader.sha256(text.encodeToByteArray())
            return if (etag == tag) CatalogAnswer.NotModified else CatalogAnswer.Body(text, tag)
        }
    }

    private fun port(id: String, name: String = id, schema: Int = 1, more: String = "") =
        """{"schemaVersion":$schema,"id":"$id","name":"$name","category":"source-port","formFactors":["vr"],"compat":[{"family":"meta"}],
            "apk":{"source":{"type":"github-release","repo":"o/r"},"assetPattern":"*.apk"},"review":{"status":"draft"}$more}"""

    private fun published(vararg ids: String) = Published(ids.associateWith { port(it) })

    private val bundle = published("one", "two")
    private val net = Net(null)
    private var time = 1_000_000_000L
    private val logged = java.util.Collections.synchronizedList(mutableListOf<String>())

    /** GamePort, opened: what it keeps is on the disk only. */
    private fun opened(carried: Published = bundle) =
        PortCatalog(File(temp.root, "port-catalog"), { carried.files[it]?.encodeToByteArray() }, net, { time }, { logged += it })

    private fun PortCatalog.ids() = runBlocking { load().ports.map { it.id } }
    private fun PortCatalog.names() = runBlocking { load().ports.map { it.name } }
    private fun PortCatalog.look(force: Boolean = false) = runBlocking { refresh(force) }
    private fun hours(count: Int) { time += count * 3_600_000L }

    @Test
    fun `the size of an app is the one of the index, and a new size is no change of the list`() {
        fun sized(size: Long) = published("one", "two").also { it.files["index.json"] = it.index.replace("\"revision\":1,", "\"revision\":1,\"sizes\":{\"*.apk\":$size},") }
        net.published = sized(42)
        val catalog = opened()
        assertNull(runBlocking { catalog.appSize("one", "*.apk") })
        catalog.look()
        assertEquals(42L, runBlocking { catalog.appSize("one", "*.apk") })
        assertNull(runBlocking { catalog.appSize("one", "other.apk") })
        assertNull(runBlocking { catalog.appSize("three", "*.apk") })
        net.published = sized(43)
        hours(13)
        assertEquals(PortListRefresh.UpToDate(2), catalog.look())
        assertEquals(43L, runBlocking { opened().appSize("one", "*.apk") })
    }

    @Test
    fun `a list kept without the sizes is downloaded again after the update of the app`() {
        net.published = published("one", "two").also { it.files["index.json"] = it.index.replace("\"revision\":1,", "\"revision\":1,\"sizes\":{\"*.apk\":42},") }
        opened().look()
        val kept = File(temp.root, "port-catalog/list.json")
        kept.writeText(kept.readText().replace("+sizes:", ":").replace(",\"sizes\":{\"*.apk\":42}", ""))
        val updated = opened()
        assertNull(runBlocking { updated.appSize("one", "*.apk") })
        updated.look()
        assertEquals(42L, runBlocking { updated.appSize("one", "*.apk") })
    }

    @Test
    fun `at the first launch the list is downloaded, then read from the device`() {
        net.published = published("one", "two", "three")
        val first = opened()
        assertEquals("shown at once", listOf("one", "two"), first.ids())
        assertEquals(PortListRefresh.Updated(3, added = 1, removed = 0), first.look())
        assertEquals("what the app carries is not downloaded", listOf("index.json", "ports/three/port.json"), net.asked)
        assertEquals(3, first.ids().size)
        net.published = null
        net.asked.clear()
        assertEquals(listOf("one", "two", "three"), opened().ids())
        assertEquals("reading asks nobody", emptyList<String>(), net.asked)
    }

    @Test
    fun `without a network the copy the app carries shows, and nobody is asked again for ten minutes`() {
        val catalog = opened()
        assertEquals(PortListRefresh.Failed(PortListRefresh.Reason.NO_ANSWER), catalog.look())
        assertEquals(listOf("one", "two"), catalog.ids())
        assertEquals(PortListRefresh.NotDue, catalog.look())
        assertEquals(1, net.asked.size)
        time += 11 * 60_000L
        net.published = published("one")
        assertEquals(PortListRefresh.Updated(1, added = 0, removed = 1), catalog.look())
    }

    @Test
    fun `the index is asked for twice a day at most, and only downloaded when it changed`() {
        net.published = bundle
        val catalog = opened()
        assertEquals(PortListRefresh.UpToDate(2), catalog.look())
        hours(11)
        assertEquals(PortListRefresh.NotDue, catalog.look())
        assertEquals("closed and opened again too", PortListRefresh.NotDue, opened().look())
        assertEquals("the button asks right now", PortListRefresh.UpToDate(2), catalog.look(force = true))
        hours(13)
        assertEquals(PortListRefresh.UpToDate(2), opened().look())
        assertEquals(listOf("index.json", "index.json", "index.json"), net.asked)
    }

    @Test
    fun `a clock set back does not stop the looks`() {
        net.published = bundle
        opened().look()
        hours(-100)
        assertEquals(PortListRefresh.UpToDate(2), opened().look())
    }

    @Test
    fun `only the manifests that changed are downloaded`() {
        net.published = Published(mapOf("one" to port("one"), "two" to port("two", "Two again")))
        val catalog = opened()
        assertEquals(PortListRefresh.Updated(2, 0, 0), catalog.look())
        assertEquals(listOf("index.json", "ports/two/port.json"), net.asked)
        assertEquals(listOf("one", "Two again"), catalog.names())
    }

    @Test
    fun `a download that was cut leaves the list as it was, and goes on from what it got`() {
        net.published = published("one", "three", "four")
        net.broken["ports/four/port.json"] = CatalogAnswer.Unavailable
        val catalog = opened()
        assertEquals(PortListRefresh.Failed(PortListRefresh.Reason.NO_ANSWER), catalog.look())
        assertEquals(listOf("one", "two"), catalog.ids())
        assertEquals(listOf("one", "two"), opened().ids())
        net.broken.clear()
        net.asked.clear()
        assertEquals(PortListRefresh.Updated(3, 2, 1), opened().look(force = true))
        assertEquals(listOf("index.json", "ports/four/port.json"), net.asked)
    }

    @Test
    fun `an answer that is not a list, or an empty one, changes nothing`() {
        val catalog = opened()
        for (text in listOf("<html>", bundle.index.dropLast(10), """{"schemaVersion":1,"ports":[]}""", """{"schemaVersion":9,"ports":[]}""")) {
            net.broken["index.json"] = CatalogAnswer.Body(text, "t")
            assertEquals(text, PortListRefresh.Failed(PortListRefresh.Reason.NOT_A_LIST), catalog.look(force = true))
            assertEquals(listOf("one", "two"), opened().ids())
        }
    }

    @Test
    fun `a manifest that is not valid, or needs a newer app, does not cost the others`() {
        net.published = Published(mapOf("one" to port("one", "New one"), "bad" to "{", "escape" to port("escape", more = ""","data":{"destination":{"strategy":"free-folder","path":"../x"}}"""), "later" to port("later", schema = 2)))
        val catalog = opened()
        assertEquals(PortListRefresh.Updated(1, added = 3, removed = 1), catalog.look())
        assertEquals(listOf("New one"), catalog.names())
        assertEquals(setOf("bad", "escape", "later"), runBlocking { catalog.load().skipped.map { it.id }.toSet() })
        assertTrue(logged.any { "bad" in it } && logged.any { "later" in it && "schema" in it })
    }

    @Test
    fun `a port whose new version cannot be used stays as it was`() {
        net.published = Published(mapOf("one" to port("one", "One of later", schema = 2), "two" to port("two", "New two")))
        val catalog = opened()
        catalog.look()
        assertEquals(listOf("one", "New two"), catalog.names())
        assertEquals(listOf("one", "New two"), opened().names())
    }

    @Test
    fun `a file that is not the one of the index leaves its port as it was, and is asked for again`() {
        net.published = Published(mapOf("one" to port("one", "New one"), "two" to port("two"), "three" to port("three")))
        net.broken["ports/one/port.json"] = CatalogAnswer.Body(port("one", "Something else"), null)
        net.broken["ports/three/port.json"] = CatalogAnswer.Missing
        val catalog = opened()
        assertEquals(PortListRefresh.UpToDate(2), catalog.look())
        assertEquals(listOf("one", "two"), catalog.names())
        net.broken.clear()
        time += 11 * 60_000L
        assertEquals(PortListRefresh.Updated(3, 1, 0), catalog.look())
        assertEquals(listOf("New one", "two", "three"), catalog.names())
    }

    @Test
    fun `a damaged file on the device is replaced, the version the app carries showing meanwhile`() {
        net.published = Published(mapOf("one" to port("one", "New one"), "two" to port("two"), "three" to port("three")))
        opened().look()
        File(temp.root, "port-catalog/manifests").listFiles()!!.filter { "New one" in it.readText() || "three" in it.readText() }.forEach { it.writeText("cut") }
        val catalog = opened()
        assertEquals(listOf("one", "two"), catalog.names())
        assertTrue("without waiting for twelve hours", catalog.look() is PortListRefresh.UpToDate)
        assertEquals(listOf("New one", "two", "three"), catalog.names())
    }

    @Test
    fun `a damaged list on the device gives way to the copy the app carries`() {
        net.published = published("one", "two", "three")
        opened().look()
        File(temp.root, "port-catalog/list.json").writeText("{\"ports\":[")
        val catalog = opened()
        assertEquals(listOf("one", "two"), catalog.ids())
        assertEquals(PortListRefresh.Updated(3, 1, 0), catalog.look())
    }

    @Test
    fun `an app updated with a newer copy is not hidden by an older download`() {
        net.published = published("one", "two")
        opened().look()
        val newer = Published(mapOf("one" to port("one", "One of the update"), "two" to port("two"), "new" to port("new")))
        val catalog = opened(newer)
        assertEquals(listOf("One of the update", "two", "new"), catalog.names())
        net.published = newer
        assertEquals("looked at right away", PortListRefresh.UpToDate(3), catalog.look())
    }

    @Test
    fun `a correction the app carries stays until the catalog has it`() {
        val carried = Published(mapOf("one" to port("one", "Corrected")))
        carried.files["replaced.json"] = """{"one":["${CatalogLoader.sha256(port("one", "Not corrected").encodeToByteArray())}"]}"""
        net.published = Published(mapOf("one" to port("one", "Not corrected"), "two" to port("two")))
        val catalog = opened(carried)
        catalog.look()
        assertEquals(listOf("Corrected", "two"), catalog.names())
        net.published = Published(mapOf("one" to port("one", "Corrected again"), "two" to port("two")))
        catalog.look(force = true)
        assertEquals(listOf("Corrected again", "two"), catalog.names())
    }

    @Test
    fun `a port that left the catalog is not offered and stays known`() {
        net.published = published("one")
        val catalog = opened()
        assertEquals(PortListRefresh.Updated(1, 0, 1), catalog.look())
        val load = runBlocking { opened().load() }
        assertEquals(listOf("one"), load.ports.map { it.id })
        assertEquals(setOf("one", "two"), load.all.map { it.id }.toSet())
        val entry = load.entryOf("two", "meta", "Quest 3")
        assertTrue(entry!!.withdrawn)
        assertFalse(entry.installable)
        assertNull(load.entryOf("three", "meta", "Quest 3"))
        net.published = published("one", "two")
        opened().look(force = true)
        assertEquals("back in the catalog", listOf("one", "two"), opened().ids())
        assertFalse(runBlocking { opened().load() }.entryOf("two", "meta", "Quest 3")!!.withdrawn)
    }

    @Test
    fun `an entry of the index that names another place is left out`() {
        net.published = Published(mapOf("one" to port("one")), extra = ""","""
            + """{"id":"evil","path":"../../evil.json","revision":1,"sha256":"${"a".repeat(64)}"},{"id":"../up","path":"ports/../up/port.json","revision":1,"sha256":"${"a".repeat(64)}"},"""
            + """{"id":"short","path":"ports/short/port.json","revision":1,"sha256":"../../x"}""")
        val catalog = opened()
        catalog.look()
        assertEquals(listOf("one"), catalog.ids())
        assertEquals(listOf("index.json"), net.asked)
    }

    @Test
    fun `a picture the app carries is its own file, another one comes from the catalog`() {
        fun media(name: String) = ""","media":{"cover":{"path":"ports/one/$name.jpg","sha256":"${"b".repeat(64)}","width":600,"height":900}}"""
        val carried = Published(mapOf("one" to port("one", more = media("cover"))))
        net.published = Published(mapOf("one" to port("one", more = media("new cover"))))
        val catalog = opened(carried)
        assertEquals("file:///android_asset/catalog/ports/one/cover.jpg", runBlocking { catalog.load() }.ports.single().media.cover!!.url)
        catalog.look()
        assertEquals("${HttpCatalogTransport.BASE}/v1/vr-ports/ports/one/new%20cover.jpg?v=bbbbbbbbbbbb", runBlocking { catalog.load() }.ports.single().media.cover!!.url)
    }

    @Test
    fun `whoever shows the list gets the new one`() = runBlocking {
        val catalog = opened()
        assertEquals(2, catalog.observe().first().ports.size)
        net.published = published("one", "two", "three")
        catalog.refresh()
        assertNotNull(catalog.observe().first { it.ports.size == 3 })
        assertEquals(setOf("list.json", "manifests"), File(temp.root, "port-catalog").list()!!.toSet())
    }

    @Test
    fun `an app updated without a connection does not say that the ports it does not carry are withdrawn`() {
        net.published = published("one", "three")
        opened().look()
        net.published = null
        val catalog = opened(published("one", "new"))
        val load = runBlocking { catalog.load() }
        assertEquals("listed as before, as nothing says otherwise", listOf("one", "new", "three"), load.ports.map { it.id })
        assertFalse(load.entryOf("three", "meta", "Quest 3")!!.withdrawn)
        assertTrue("the last list that was downloaded had left it out", load.entryOf("two", "meta", "Quest 3")!!.withdrawn)
        assertTrue(catalog.look() is PortListRefresh.Failed)
        assertFalse(runBlocking { catalog.load() }.entryOf("three", "meta", "Quest 3")!!.withdrawn)
        net.published = published("one", "new")
        catalog.look(force = true)
        assertTrue("now a list says it", runBlocking { catalog.load() }.entryOf("three", "meta", "Quest 3")!!.withdrawn)
    }

    @Test
    fun `an index with too many ports, or too large, is not a list`() {
        val catalog = opened()
        val many = Published((0..CatalogLoader.MAX_PORTS).associate { "port-$it" to "{}" })
        net.published = many
        assertEquals(PortListRefresh.Failed(PortListRefresh.Reason.NOT_A_LIST), catalog.look(force = true))
        assertEquals("no manifest of it is asked for", listOf("index.json"), net.asked)
        net.published = published("one")
        net.broken["index.json"] = CatalogAnswer.TooLarge
        assertEquals(PortListRefresh.Failed(PortListRefresh.Reason.NOT_A_LIST), catalog.look(force = true))
        net.broken["index.json"] = CatalogAnswer.Body(net.published!!.index + " ".repeat(CatalogLoader.MAX_INDEX_BYTES), null)
        assertEquals(PortListRefresh.Failed(PortListRefresh.Reason.NOT_A_LIST), catalog.look(force = true))
        assertEquals(listOf("one", "two"), catalog.ids())
    }

    @Test
    fun `a manifest too large costs its port alone`() {
        val huge = port("huge") + " ".repeat(CatalogLoader.MAX_MANIFEST_BYTES)
        net.published = Published(mapOf("one" to port("one", "New one"), "huge" to huge, "larger" to port("larger")))
        net.broken["ports/larger/port.json"] = CatalogAnswer.TooLarge
        val catalog = opened()
        catalog.look()
        assertEquals(listOf("New one"), catalog.names())
    }

    @Test
    fun `whatever is received or goes wrong, a refresh ends with an answer`() {
        val deep = "[".repeat(100_000)
        net.published = Published(mapOf("one" to port("one", "New one"), "deep" to port("deep", more = ""","unknown":$deep"""), "source" to port("source", more = ""","data":{"sources":[{"id":"../../DCIM","type":"user-file"}]}""")))
        val catalog = opened()
        assertTrue(catalog.look() is PortListRefresh.Updated)
        assertEquals(listOf("New one"), catalog.names())
        net.broken["index.json"] = CatalogAnswer.Body(deep, null)
        assertEquals(PortListRefresh.Failed(PortListRefresh.Reason.NOT_A_LIST), catalog.look(force = true))
        val failing = PortCatalog(File(temp.root, "other"), { bundle.files[it]?.encodeToByteArray() }, { _, _ -> error("not foreseen") }, { time }, { logged += it })
        assertTrue(failing.look(force = true) is PortListRefresh.Failed)
        assertEquals(listOf("one", "two"), failing.ids())
    }

    @Test
    fun `a folder that cannot be written still shows what the app carries`() {
        val file = temp.newFile("a file, not a folder")
        val catalog = PortCatalog(file, { bundle.files[it]?.encodeToByteArray() }, net, { time }, { logged += it })
        assertEquals(listOf("one", "two"), catalog.ids())
        net.published = published("one", "three")
        assertEquals(PortListRefresh.Failed(PortListRefresh.Reason.NOT_SAVED), catalog.look())
        assertEquals(listOf("one", "two"), catalog.ids())
    }
}
