package app.gameport.core.patch

import app.gameport.core.patch.json.element
import app.gameport.core.patch.patches.SteamFrameExtensionsPatch
import app.gameport.core.patch.patches.XrLayerPatch
import com.reandroid.apk.ApkModule
import com.reandroid.archive.ArchiveFile
import com.reandroid.archive.io.ZipFileInput
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import com.reandroid.json.JSONArray
import com.reandroid.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SteamFrameExtensionsPatchTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** The layer's manifest once both patches ran, in their order, on an Unreal game whose engine library holds [engine] and which came with [files]. Null when none is written. */
    private fun layerManifestAfterPatching(engine: String, files: Map<String, ByteArray> = emptyMap(), withLayer: Boolean = true, appId: Int = 1): String? {
        val android = AndroidManifestBlock().apply {
            packageName = "com.example.game"
            getOrCreateApplicationElement()
            refresh()
        }.bytes
        val zip = folder.newFile().also { file ->
            ZipOutputStream(file.outputStream()).use { out ->
                for ((name, bytes) in mapOf("AndroidManifest.xml" to android, "lib/arm64-v8a/libUE4.so" to engine.toByteArray()) + files) {
                    out.putNextEntry(ZipEntry(name))
                    out.write(bytes)
                    out.closeEntry()
                }
            }
        }
        val archive = ArchiveFile(ZipFileInput(zip))
        return ApkModule("base", archive.createZipEntryMap()).apply { setCloseable(archive) }.use { apk ->
            val session = PatchSession(apk, null, folder.newFolder())
            val context = PatchContext(steamAppId = appId, steamId = 1L, personaName = "player", isVr = true, deviceFamily = "pico")
            val none = BinarySource { ByteArray(0).inputStream() }
            val assets = PatchAssets(shim = none, hookDex = none, xrLayer = if (withLayer) BinarySource { ByteArray(4).inputStream() } else null)
            XrLayerPatch.apply(session, context, assets)
            SteamFrameExtensionsPatch.apply(session, context, assets)
            session.additions[XrLayerPatch.MANIFEST_PATH]?.toString(Charsets.UTF_8)
        }
    }

    @Test
    fun `a game fresh from Steam, which has no layer yet, is offered the extensions by its first patch`() {
        assertEquals(XrLayerPatch.manifest(offersMetaControllers = false, offersSteamFrame = true), layerManifestAfterPatching("xx LogSteamFrame yy"))
    }

    @Test
    fun `a game patched again is offered them too, whatever its old layer offered`() {
        val old = mapOf(XrLayerPatch.MANIFEST_PATH to XrLayerPatch.manifest(offersMetaControllers = false).toByteArray())
        assertEquals(XrLayerPatch.manifest(offersMetaControllers = false, offersSteamFrame = true), layerManifestAfterPatching("xx LogSteamFrame yy", old))
    }

    @Test
    fun `a fresh game without the plugin, or without the layer, is offered nothing`() {
        assertEquals(XrLayerPatch.manifest(offersMetaControllers = false), layerManifestAfterPatching("xx LogOpenXR yy"))
        assertEquals(null, layerManifestAfterPatching("xx LogSteamFrame yy", withLayer = false))
    }

    @Test
    fun `Sushi Ben and its demo alone are offered the foveation that follows the eyes, and only with the plugin`() {
        for (id in listOf(2419240, 2773840)) {
            assertTrue(layerManifestAfterPatching("xx LogSteamFrame yy", appId = id)!!.contains("XR_META_foveation_eye_tracked"))
            assertFalse(layerManifestAfterPatching("xx LogOpenXR yy", appId = id)!!.contains("XR_META_foveation_eye_tracked"))
        }
        assertFalse(layerManifestAfterPatching("xx LogSteamFrame yy")!!.contains("XR_META_foveation_eye_tracked"))
    }

    @Test
    fun `a game without the plugin is left alone`() {
        val d = SteamFrameExtensionsPatch.decide(carriesPlugin = false)
        assertFalse(d.detected)
        assertFalse(d.offered)
    }

    @Test
    fun `a game with the plugin is offered the extensions on any headset, whatever the player's choice, which the layer reads at every start`() {
        val d = SteamFrameExtensionsPatch.decide(carriesPlugin = true)
        assertTrue(d.detected)
        assertTrue(d.offered)
    }

    @Test
    fun `the two marks have different names so that one can be told without the other`() {
        assertEquals(false, SteamFrameExtensionsPatch.META_PLUGIN == SteamFrameExtensionsPatch.META_OFFERED)
    }

    private fun manifest() = JSONObject().put("nodes", JSONArray().put(
        JSONObject().put("node_type", "element").put("name", "manifest").put("nodes", JSONArray().put(element("application", children = emptyList()))),
    ))

    private fun marks(root: JSONObject, key: String) = Regex(Regex.escape(key)).findAll(root.toString()).count()

    @Test
    fun `a mark is written once whatever the number of passes, and taken away`() {
        val root = manifest()
        repeat(3) { SteamFrameExtensionsPatch.mark(root, SteamFrameExtensionsPatch.META_PLUGIN, present = true) }
        assertEquals(1, marks(root, SteamFrameExtensionsPatch.META_PLUGIN))
        SteamFrameExtensionsPatch.mark(root, SteamFrameExtensionsPatch.META_PLUGIN, present = false)
        assertEquals(0, marks(root, SteamFrameExtensionsPatch.META_PLUGIN))
    }

    @Test
    fun `the two marks are written and taken away apart`() {
        val root = manifest()
        SteamFrameExtensionsPatch.mark(root, SteamFrameExtensionsPatch.META_PLUGIN, present = true)
        SteamFrameExtensionsPatch.mark(root, SteamFrameExtensionsPatch.META_OFFERED, present = true)
        SteamFrameExtensionsPatch.mark(root, SteamFrameExtensionsPatch.META_OFFERED, present = false)
        assertEquals(1, marks(root, SteamFrameExtensionsPatch.META_PLUGIN))
        assertEquals(0, marks(root, SteamFrameExtensionsPatch.META_OFFERED))
    }

    @Test
    fun `the library is searched in blocks, whatever the place of the name or the way the stream gives its bytes`() {
        val mark = SteamFrameExtensionsPatch.STEAM_FRAME_PLUGIN_MARK
        // A stream that gives a few bytes at a time.
        val slow = object : java.io.InputStream() {
            private val data = ByteArray(2_500_000) + mark
            private var at = 0
            override fun read() = if (at < data.size) data[at++].toInt() and 0xff else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int = if (at >= data.size) -1 else minOf(len, 7, data.size - at).also { System.arraycopy(data, at, b, off, it); at += it }
        }
        assertTrue(SteamFrameExtensionsPatch.streamContains(slow, mark))
        assertFalse(SteamFrameExtensionsPatch.streamContains(java.io.ByteArrayInputStream(ByteArray(0)), mark))
        assertTrue(SteamFrameExtensionsPatch.streamContains(java.io.ByteArrayInputStream(mark), mark))
        assertTrue(SteamFrameExtensionsPatch.streamContains(java.io.ByteArrayInputStream(ByteArray(10) + mark), mark))
    }

    @Test
    fun `the plugin is known from any of its names, written as ASCII or as UTF-16, and not from the engine's own`() {
        val marks = SteamFrameExtensionsPatch.STEAM_FRAME_PLUGIN_MARKS
        fun found(data: ByteArray) = SteamFrameExtensionsPatch.streamContainsAny(java.io.ByteArrayInputStream(data), marks)
        assertTrue(found(ByteArray(100) + "LogSteamFrame".toByteArray(Charsets.US_ASCII)))
        assertTrue(found(ByteArray(100) + "LogSteamFrame".toByteArray(Charsets.UTF_16LE)))
        assertTrue(found("xx XR_VALVE_frame_controller_interaction yy".toByteArray()))
        assertTrue(found("FrameController_Left_DPadUp_Click".toByteArray(Charsets.UTF_16LE)))
        assertTrue(found(ByteArray((1 shl 20) - 5) + "LogSteamFrame".toByteArray()))
        // What every Unreal game carries is not a mark.
        assertFalse(found("XR_EXT_dpad_binding LogOpenXR FrameRate LogSteam".toByteArray()))
        assertFalse(found(ByteArray(3_000_000)))
        assertFalse(SteamFrameExtensionsPatch.streamContainsAny(java.io.ByteArrayInputStream(ByteArray(5)), emptyList()))
    }
}
