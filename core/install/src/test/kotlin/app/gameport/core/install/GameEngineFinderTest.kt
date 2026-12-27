package app.gameport.core.install

import app.gameport.core.model.GameEngine
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The bytes of the files are laid out as they were read in real games (Unity 2019.4, 2022.3, 6000.3 and 6000.6). */
class GameEngineFinderTest {
    @get:Rule val folder = TemporaryFolder()

    private fun apk(vararg entries: Pair<String, ByteArray>): File = folder.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { out ->
            entries.forEach { (path, bytes) -> out.putNextEntry(ZipEntry(path)); out.write(bytes); out.closeEntry() }
        }
    }

    private fun find(vararg apks: File, manifest: Map<String, String> = emptyMap(), clock: () -> Long = { 0 }) = GameEngineFinder.find(apks.toList(), manifest::get, clock = clock)

    private fun data(version: String) = ByteArray(11) + byteArrayOf(0x16) + ByteArray(36) + "$version\u0000".toByteArray() + byteArrayOf(13, 0, 0, 0) + ByteArray(5_000)

    private fun bundle(version: String) = "UnityFS\u0000".toByteArray() + byteArrayOf(0, 0, 0, 8) + "5.x.x\u0000$version\u0000".toByteArray() + ByteArray(5_000)

    /** What Unity's library holds of versions: its own, plain and with its build, the one of its branch, and one of an old format. */
    private fun library(version: String, before: Int = 300_000) =
        ByteArray(before) + "\u00002018.3.0a1\u0000$version-fa21a270ab12\u0000${version}_f7f8ed4d1e24\u0000$version (f7f8ed4d1e24)\u0000$version\u0000".toByteArray() + ByteArray(1_000)

    private val noVersion = ByteArray(2_000)

    @Test
    fun `an Unreal game gives the version of its manifest, under either name of the engine`() {
        for ((entry, version) in listOf("unreal" to "5.8.4", "unreal" to "5.1.1", "ue4" to "4.27.2")) {
            assertEquals(GameEngineFinder.Found(GameEngine("unreal", version), true), find(apk("a" to noVersion), manifest = mapOf("com.epicgames.$entry.GameActivity.EngineVersion" to version)))
        }
    }

    @Test
    fun `without a usable version in its manifest, Unreal gives the one of its branch, or none`() {
        fun of(version: String?, branch: String?) = find(
            apk("lib/arm64-v8a/libUnreal.so" to noVersion),
            manifest = listOfNotNull(version?.let { "com.epicgames.unreal.GameActivity.EngineVersion" to it }, branch?.let { "com.epicgames.unreal.GameActivity.EngineBranch" to it }).toMap(),
        ).engine
        assertEquals(GameEngine("unreal", "5.8"), of(null, "++UE5+Release-5.8"))
        assertEquals(GameEngine("unreal", "4.27"), of("\${version}", "++UE4+Partner-Oculus-4.27"))
        assertEquals(GameEngine("unreal"), of(null, "++UE5+Main"))
        assertEquals(GameEngine("unreal"), of("a name", null))
    }

    @Test
    fun `an Unreal game without these entries is told by its library, whatever its name and wherever it is`() {
        for (name in listOf("libUnreal.so", "libUE4.so", "libUE5.so")) assertEquals(GameEngine("unreal"), find(apk("a" to noVersion), apk("lib/arm64-v8a/$name" to noVersion)).engine)
        // Other entries of the same maker, for its services, say nothing of the engine.
        assertNull(find(apk("a" to noVersion), manifest = mapOf("com.epicgames.mobile.eossdk" to "1")).engine)
    }

    @Test
    fun `a Unity game gives the version of its data`() {
        assertEquals(GameEngine("unity", "6000.3.18f1"), find(apk("assets/bin/Data/globalgamemanagers" to data("6000.3.18f1"), "lib/arm64-v8a/libunity.so" to library("6000.6.0f1"))).engine)
    }

    @Test
    fun `a Unity game whose data are in one archive gives the version of its header`() {
        val lib = "lib/arm64-v8a/libunity.so" to noVersion
        for (version in listOf("2019.3.1f1", "2022.3.62f3", "6000.6.0f1")) assertEquals(GameEngine("unity", version), find(apk("assets/bin/Data/data.unity3d" to bundle(version), lib)).engine)
        // Only the header counts, not what the archive holds after it.
        assertEquals(GameEngine("unity"), find(apk("assets/bin/Data/data.unity3d" to bundle("0.0.0") + "2022.3.62f3".toByteArray(), lib)).engine)
        assertNull(GameEngineFinder.unityVersionOfBundle(bundle("0.0.0").copyOf(27) + "2022.3.62f3\u0000".toByteArray()))
        assertNull(GameEngineFinder.unityVersionOfBundle("UnityFS\u0000".toByteArray()))
        assertNull(GameEngineFinder.unityVersionOfBundle("Other\u0000 2022.3.62f3\u0000".toByteArray()))
    }

    @Test
    fun `a Unity game whose data hold no version, or are not in the APK, gives the one of its library`() {
        val library = "lib/arm64-v8a/libunity.so" to library("6000.0.85f2")
        val unity = GameEngineFinder.Found(GameEngine("unity", "6000.0.85f2"), true)
        assertEquals(unity, find(apk(library)))
        assertEquals(unity, find(apk(library, "assets/bin/Data/globalgamemanagers" to data("0.0.0"))))
        assertEquals(unity, find(apk(library, "assets/bin/Data/data.unity3d" to bundle("0.0.0"))))
        // The data and the library in splits, and a library for older processors only.
        assertEquals(unity, find(apk("a" to noVersion), apk("assets/bin/Data/data.unity3d" to bundle("6000.0.85f2")), apk("lib/arm64-v8a/libunity.so" to noVersion)))
        assertEquals(unity, find(apk("lib/armeabi-v7a/libunity.so" to library.second)))
    }

    @Test
    fun `a Unity game with no version anywhere is still a Unity game`() {
        assertEquals(GameEngineFinder.Found(GameEngine("unity"), true), find(apk("lib/arm64-v8a/libunity.so" to noVersion)))
    }

    @Test
    fun `only a number with the shape of a version is taken from the data`() {
        assertEquals("6000.3.12f1", GameEngineFinder.unityVersionOfData(ByteArray(40) { 7 } + "6000.3.12f1".toByteArray() + ByteArray(20)))
        for (text in listOf("", "1.2.3.4.5 and 6000.3.12", "x16000.3.12f1y")) assertNull(text, GameEngineFinder.unityVersionOfData(text.toByteArray()))
        assertNull(GameEngineFinder.unityVersionOfData(ByteArray(600) + "6000.3.12f1".toByteArray()))
    }

    private fun inLibrary(bytes: ByteArray) = GameEngineFinder.unityVersionOfLibrary(ByteArrayInputStream(bytes)) { true }

    @Test
    fun `the library's version is found wherever it falls between two pieces of the reading`() {
        val text = "2022.3.62f3_96770f904ca7\u0000".toByteArray()
        for (at in 256 * 1024 - 120..256 * 1024 + 20) assertEquals("$at", "2022.3.62f3", inLibrary(ByteArray(at) + text + ByteArray(400_000)))
        assertEquals("2022.3.62f3", inLibrary(text))
        assertEquals("2022.3.62f3", inLibrary(ByteArray(300_000) + "2022.3.62f3 (96770f904ca7)".toByteArray()))
        assertEquals("2022.3.62f1", inLibrary("2022.3.62f1c1 (96770f904ca7)".toByteArray()))
    }

    @Test
    fun `a version of the library that is not surely Unity's own is not taken`() {
        assertNull(inLibrary("2018.3.0a1\u0000 6000.6.0f1\u0000 6000.6.0f1-fa21a270ab12\u0000 2022.3.62f2-4af31df585-v2".toByteArray()))
        assertNull(inLibrary("6000.6.0f1_f7f8ed4d1e24\u00006000.6.1f1_a7f8ed4d1e24\u0000".toByteArray()))
        assertNull(inLibrary("16000.6.0f1_f7f8ed4d1e24\u0000 6000.6.0f1_f7f8ed4d1e24aa".toByteArray()))
    }

    @Test
    fun `reading the library stops when it takes too long, once for all of them, and that answer is kept`() {
        var now = 0L
        val long = library("6000.0.85f2", before = 3_000_000)
        val slow = arrayOf(apk("lib/arm64-v8a/libunity.so" to long, "lib/armeabi-v7a/libunity.so" to long), apk("lib/x86_64/libunity.so" to long))
        assertEquals(GameEngineFinder.Found(GameEngine("unity"), complete = true), find(*slow, clock = { now.also { now += 1_000 } }))
        assertTrue(now < 10_000)
    }

    @Test
    fun `without the search, the library is not read, and only an answer it would change is not kept`() {
        val library = "lib/arm64-v8a/libunity.so" to library("6000.0.85f2")
        fun quick(vararg entries: Pair<String, ByteArray>) = GameEngineFinder.find(listOf(apk(*entries)), { null }, search = false, clock = { error("the library was read") })
        assertEquals(GameEngineFinder.Found(GameEngine("unity"), complete = false), quick(library))
        assertEquals(GameEngineFinder.Found(GameEngine("unity", "6000.0.85f2"), complete = true), quick(library, "assets/bin/Data/data.unity3d" to bundle("6000.0.85f2")))
        assertEquals(GameEngineFinder.Found(GameEngine("unreal"), complete = true), quick("lib/arm64-v8a/libUnreal.so" to noVersion))
        assertEquals(GameEngineFinder.Found(null, complete = true), quick("a" to noVersion))
    }

    @Test
    fun `what is kept goes with the games that are no longer installed`() {
        val cache = EngineCache(File(folder.root, "kept"))
        var reads = 0
        fun of(name: String) = cache.of(name, 1) { reads++; GameEngineFinder.Found(GameEngine("godot"), true) }
        cache.keepOnly(emptySet())
        for (name in listOf("a", "b", "c")) of(name)
        cache.keepOnly(setOf("a", "b"))
        cache.forget("b")
        cache.forget("never.kept")
        assertEquals(listOf("a"), File(folder.root, "kept").list()!!.toList())
        for (name in listOf("a", "b", "c")) of(name)
        assertEquals(5, reads)
    }

    @Test
    fun `reading the library stops after a number of bytes`() {
        var given = 0L
        val endless = object : java.io.InputStream() {
            override fun read() = 0.also { given++ }
            override fun read(b: ByteArray, off: Int, len: Int) = len.also { given += it }
        }
        assertNull(GameEngineFinder.unityVersionOfLibrary(endless) { true })
        assertTrue("$given", given in 64L * 1024 * 1024..65L * 1024 * 1024)
    }

    @Test
    fun `Godot and a wrapped web page are told by the files only they have`() {
        assertEquals(GameEngine("godot"), find(apk("lib/arm64-v8a/libgodot_android.so" to noVersion)).engine)
        assertEquals(GameEngine("web"), find(apk("assets/www/index.html" to noVersion, "assets/www/cordova.js" to noVersion)).engine)
        assertEquals(GameEngine("web"), find(apk("assets/public/index.html" to noVersion, "assets/capacitor.config.json" to noVersion)).engine)
        // A game of an engine that shows a page is of that engine.
        assertEquals(GameEngine("unity"), find(apk("assets/www/cordova.js" to noVersion), apk("lib/arm64-v8a/libunity.so" to noVersion)).engine)
    }

    @Test
    fun `anything else says nothing`() {
        assertEquals(GameEngineFinder.Found(null, true), find(apk("lib/arm64-v8a/libmain.so" to noVersion, "assets/www/index.html" to noVersion)))
        assertEquals(GameEngineFinder.Found(null, false), find())
    }

    @Test
    fun `a file that cannot be read is not a proof, and what is said without it is not kept`() {
        val broken = folder.newFile().apply { writeBytes(noVersion) }
        val missing = File(folder.root, "none.apk")
        for (bad in listOf(broken, missing)) {
            assertEquals(GameEngineFinder.Found(null, false), find(apk("assets/www/cordova.js" to noVersion), bad))
            assertEquals(GameEngineFinder.Found(GameEngine("unity"), false), find(bad, apk("lib/arm64-v8a/libunity.so" to noVersion)))
            assertEquals(GameEngineFinder.Found(GameEngine("unity", "6000.3.18f1"), true), find(bad, apk("assets/bin/Data/globalgamemanagers" to data("6000.3.18f1"))))
        }
    }

    @Test
    fun `the engine is read once for each update of a package, and again after a reading that failed`() {
        val cache = EngineCache(File(folder.root, "kept"))
        var reads = 0
        fun of(updated: Long?, engine: GameEngine?, complete: Boolean = true, name: String = "a.game") = cache.of(name, updated) { reads++; GameEngineFinder.Found(engine, complete) }
        val unity = GameEngine("unity", "6000.3.18f1")
        assertNull(of(1, null, complete = false))
        assertEquals(unity, of(1, unity))
        assertEquals(unity, of(1, null))
        assertEquals(2, reads)
        // Another package, an update of this one, one without a version, and one of no known engine: each is read once.
        for ((updated, engine) in listOf(2L to GameEngine("unreal"), 3L to null)) repeat(2) { assertEquals(engine, of(updated, engine.takeIf { _ -> it == 0 })) }
        assertNull(of(3, null, name = "b.game"))
        assertEquals(5, reads)
        // A file that was cut is read again, and a package whose date is not known is never kept.
        File(folder.root, "kept/a.game").writeText("${GameEngineFinder.REVISION} 3\nunity\n60")
        assertEquals(unity, of(3, unity))
        repeat(2) { assertEquals(unity, of(null, unity)) }
        assertEquals(8, reads)
    }

    @Test
    fun `an engine that cannot be kept is still said`() {
        val cache = EngineCache(folder.newFile())
        repeat(2) { assertEquals(GameEngine("godot"), cache.of("a.game", 1) { GameEngineFinder.Found(GameEngine("godot"), true) }) }
    }
}
