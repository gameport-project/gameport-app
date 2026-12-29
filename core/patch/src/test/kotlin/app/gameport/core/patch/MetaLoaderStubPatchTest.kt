package app.gameport.core.patch

import app.gameport.core.patch.patches.MetaLoaderStubPatch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaLoaderStubPatchTest {
    private fun context(family: String?, isVr: Boolean? = true) =
        PatchContext(steamAppId = 1, steamId = 2, personaName = "test", isVr = isVr, deviceFamily = family)

    private val stub = "a small stub".toByteArray()
    private val recent = "xx LoaderInitData not initialized xx".toByteArray()
    private val withLayers = "xx openxr/1/api_layers/implicit.d LoaderInitData not initialized".toByteArray()

    private fun wanted(context: PatchContext, shipped: ByteArray, plugin: Boolean = false) =
        MetaLoaderStubPatch.wanted(context, shipped) { plugin }

    @Test
    fun `the stub is replaced on a headset that is not a Quest`() {
        assertTrue(wanted(context("pico"), stub))
        assertTrue(wanted(context("openxr"), stub))
        assertTrue(wanted(context("pico", isVr = null), stub))
        assertFalse(wanted(context("pico"), recent))
    }

    @Test
    fun `on a Quest a loader that cannot load the layer is replaced for a game with Valve's plugin`() {
        assertTrue(wanted(context("meta"), recent, plugin = true))
        assertFalse(wanted(context("meta"), recent, plugin = false))
        assertFalse(wanted(context("meta"), withLayers, plugin = true))
    }

    @Test
    fun `a flat game and an unknown device are left alone`() {
        assertFalse(wanted(context("pico", isVr = false), stub, plugin = true))
        assertFalse(wanted(context("meta", isVr = false), stub, plugin = true))
        assertFalse(wanted(context(null), stub, plugin = true))
    }
}
