package app.gameport.core.patch

import app.gameport.core.model.vr.VrPlatforms
import app.gameport.core.patch.json.element
import app.gameport.core.patch.json.elem
import app.gameport.core.patch.json.elemEach
import app.gameport.core.patch.json.ManifestAttr
import app.gameport.core.patch.json.named
import app.gameport.core.patch.json.nameAttribute
import app.gameport.core.patch.json.namedElement
import app.gameport.core.patch.patches.VrGameActivityPatch
import app.gameport.core.patch.patches.VrLauncherPatch
import com.reandroid.json.JSONArray
import com.reandroid.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VrEntryPatchesTest {
    private val launcher = "android.intent.category.LAUNCHER"
    private val vr = VrPlatforms.allImmersiveLauncherCategories

    private fun filter(vararg categories: String) =
        element("intent-filter", children = listOf(namedElement("action", "android.intent.action.MAIN")) + categories.map { namedElement("category", it) })

    private fun activity(name: String, vararg filters: JSONObject) =
        element("activity", ManifestAttr("name", 16842755, "STRING", name), children = filters.toList())

    private fun manifest(vararg activities: JSONObject): JSONObject =
        JSONObject().put("node_type", "element").put("name", "manifest").put(
            "nodes",
            JSONArray().put(element("application", children = activities.toList())),
        ).let { JSONObject().put("nodes", JSONArray().put(it)) }

    private fun filtersOf(root: JSONObject, activityName: String): List<List<String>> {
        val application = root.elem<JSONArray>("nodes").elemEach<JSONObject> { named("manifest") }.single()
            .elem<JSONArray>("nodes").elemEach<JSONObject> { named("application") }.single()
        val activity = application.elem<JSONArray>("nodes").elemEach<JSONObject> { named("activity") }.single { it.nameAttribute() == activityName }
        return activity.elem<JSONArray>("nodes").elemEach<JSONObject> { named("intent-filter") }
            .map { f -> f.elem<JSONArray>("nodes").elemEach<JSONObject> { named("category") }.mapNotNull { it.nameAttribute() }.reversed() }.reversed()
    }

    private val game = "com.epicgames.unreal.GameActivity"

    private fun splashThenGame() = manifest(
        activity("com.epicgames.unreal.SplashActivity", filter(launcher)),
        activity(game),
    )

    @Test
    fun `an Unreal GameActivity behind a splash activity gets a VR entry that is not a launcher`() {
        val root = splashThenGame()
        VrLauncherPatch.patchManifest(root)
        VrGameActivityPatch.patchManifest(root)
        assertEquals(listOf(listOf(launcher) + vr), filtersOf(root, "com.epicgames.unreal.SplashActivity"))
        val added = filtersOf(root, game).single()
        assertFalse(launcher in added)
        assertTrue(added.containsAll(vr))
    }

    @Test
    fun `an Unreal 4 GameActivity behind its splash activity gets the same VR entry`() {
        val unreal4 = "com.epicgames.ue4.GameActivity"
        val root = manifest(activity("com.epicgames.ue4.SplashActivity", filter(launcher)), activity(unreal4))
        VrLauncherPatch.patchManifest(root)
        VrGameActivityPatch.patchManifest(root)
        val added = filtersOf(root, unreal4).single()
        assertFalse(launcher in added)
        assertTrue(added.containsAll(vr))
        repeat(2) { VrLauncherPatch.patchManifest(root); VrGameActivityPatch.patchManifest(root) }
        assertEquals(1, filtersOf(root, unreal4).size)
    }

    @Test
    fun `a later Unreal package is found by its pattern, and a name that is not the engine's is not`() {
        assertTrue(VrGameActivityPatch.isGameActivity("com.epicgames.ue4.GameActivity"))
        assertTrue(VrGameActivityPatch.isGameActivity("com.epicgames.unreal.GameActivity"))
        assertTrue(VrGameActivityPatch.isGameActivity("com.epicgames.ue6.GameActivity"))
        assertFalse(VrGameActivityPatch.isGameActivity("com.example.ue4.GameActivity"))
        assertFalse(VrGameActivityPatch.isGameActivity("com.epicgames.ue4.SplashActivity"))
        assertFalse(VrGameActivityPatch.isGameActivity("com.epicgames.GameActivity"))
        assertFalse(VrGameActivityPatch.isGameActivity(null))
    }

    @Test
    fun `patching again changes nothing`() {
        val once = splashThenGame().also { VrLauncherPatch.patchManifest(it); VrGameActivityPatch.patchManifest(it) }
        val twice = splashThenGame().also { repeat(2) { _ -> VrLauncherPatch.patchManifest(it); VrGameActivityPatch.patchManifest(it) } }
        assertEquals(filtersOf(once, game), filtersOf(twice, game))
        assertEquals(filtersOf(once, "com.epicgames.unreal.SplashActivity"), filtersOf(twice, "com.epicgames.unreal.SplashActivity"))
    }

    @Test
    fun `a GameActivity that is the launcher entry is not given a second one`() {
        val root = manifest(activity(game, filter(launcher)))
        VrLauncherPatch.patchManifest(root)
        VrGameActivityPatch.patchManifest(root)
        assertEquals(listOf(listOf(launcher) + vr), filtersOf(root, game))
    }

    @Test
    fun `another activity is left alone`() {
        val root = manifest(activity("com.example.Main", filter(launcher)), activity("com.example.Other"))
        VrLauncherPatch.patchManifest(root)
        VrGameActivityPatch.patchManifest(root)
        assertEquals(emptyList<List<String>>(), filtersOf(root, "com.example.Other"))
    }

    @Test
    fun `the game is marked when it was given the entry, and only then`() {
        val given = splashThenGame().also { VrLauncherPatch.patchManifest(it); VrGameActivityPatch.patchManifest(it) }
        assertTrue(given.toString().contains("app.gameport.vr_game_activity"))
        val notGiven = manifest(activity(game, filter(launcher))).also { VrLauncherPatch.patchManifest(it); VrGameActivityPatch.patchManifest(it) }
        assertFalse(notGiven.toString().contains("app.gameport.vr_game_activity"))
    }

    @Test
    fun `turned off, the entry this patch gave is taken away with its mark, and the launcher is left`() {
        val root = splashThenGame().also { VrLauncherPatch.patchManifest(it); VrGameActivityPatch.patchManifest(it) }
        assertTrue(root.toString().contains("app.gameport.vr_game_activity"))
        VrGameActivityPatch.patchManifest(root, enabled = false)
        assertEquals(emptyList<List<String>>(), filtersOf(root, game))
        assertFalse(root.toString().contains("app.gameport.vr_game_activity"))
        assertEquals(listOf(listOf(launcher) + vr), filtersOf(root, "com.epicgames.unreal.SplashActivity"))
    }

    @Test
    fun `turned off, a game that was never given the entry stays as it is, and an entry it came with is kept`() {
        val plain = splashThenGame().also { VrGameActivityPatch.patchManifest(it, enabled = false) }
        assertEquals(emptyList<List<String>>(), filtersOf(plain, game))
        val own = manifest(activity(game, filter(launcher))).also { VrGameActivityPatch.patchManifest(it, enabled = false) }
        assertEquals(listOf(listOf(launcher)), filtersOf(own, game))
    }

    @Test
    fun `turned off then on again, the entry comes back once`() {
        val root = splashThenGame().also { VrLauncherPatch.patchManifest(it); VrGameActivityPatch.patchManifest(it); VrGameActivityPatch.patchManifest(it, enabled = false); VrGameActivityPatch.patchManifest(it) }
        assertEquals(1, filtersOf(root, game).size)
    }

    @Test
    fun `a game that already holds the entry without a mark gets the mark once, whatever the number of passes`() {
        // As an earlier version left it: the VR-only entry on the game activity, and no mark.
        val root = manifest(activity("com.epicgames.unreal.SplashActivity", filter(launcher)), activity(game, filter(*vr.toTypedArray())))
        assertFalse(root.toString().contains("app.gameport.vr_game_activity"))
        repeat(3) { VrGameActivityPatch.patchManifest(root) }
        assertEquals(1, Regex("app.gameport.vr_game_activity").findAll(root.toString()).count())
        assertEquals(1, filtersOf(root, game).size)
    }

    @Test
    fun `an entry the game came with that looks the same is never marked as ours when it has a launcher category`() {
        val root = manifest(activity(game, filter(launcher)))
        VrGameActivityPatch.patchManifest(root)
        assertFalse(root.toString().contains("app.gameport.vr_game_activity"))
    }

    @Test
    fun `a flat game loses the immersive categories and keeps the rest of its launcher entry`() {
        val root = manifest(activity("com.example.Main", filter(launcher, *vr.toTypedArray())))
        VrLauncherPatch.unmarkManifest(root)
        assertEquals(listOf(listOf(launcher)), filtersOf(root, "com.example.Main"))
    }

    @Test
    fun `unmarking leaves the activities with no immersive category as they are`() {
        val root = manifest(activity("com.example.Main", filter(launcher)), activity("com.example.Other", filter("android.intent.category.DEFAULT")), activity("com.example.None"))
        VrLauncherPatch.unmarkManifest(root)
        assertEquals(listOf(listOf(launcher)), filtersOf(root, "com.example.Main"))
        assertEquals(listOf(listOf("android.intent.category.DEFAULT")), filtersOf(root, "com.example.Other"))
        assertEquals(emptyList<List<String>>(), filtersOf(root, "com.example.None"))
    }

    @Test
    fun `unmarking takes the VR-only entry of a game activity down to a plain one`() {
        val root = splashThenGame()
        VrLauncherPatch.patchManifest(root)
        VrGameActivityPatch.patchManifest(root)
        VrLauncherPatch.unmarkManifest(root)
        assertEquals(listOf(listOf(launcher)), filtersOf(root, "com.epicgames.unreal.SplashActivity"))
        assertTrue(filtersOf(root, game).flatten().none { it in vr })
    }

    @Test
    fun `a game marked again after being unmarked gets its VR entry back`() {
        val root = manifest(activity("com.example.Main", filter(launcher, *vr.toTypedArray())))
        VrLauncherPatch.unmarkManifest(root)
        VrLauncherPatch.patchManifest(root)
        assertEquals(listOf(listOf(launcher) + vr), filtersOf(root, "com.example.Main"))
    }
}
