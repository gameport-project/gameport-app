package app.gameport.core.ports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseAssetsTest {
    private val sha = "a".repeat(64)
    private val release = """
        {"tag_name":"v1.2","draft":false,"prerelease":false,"assets":[
          {"name":"SourceVR-0.1.28.apk","size":771974420,"browser_download_url":"https://example.org/a.apk","digest":"sha256:$sha"},
          {"name":"SourceVR-pico-0.1.28.apk","size":771974420,"browser_download_url":"https://example.org/p.apk"},
          {"name":"SourceVRCore-0.1.28.apk","size":740888356,"browser_download_url":"https://example.org/c.apk"}
        ],"unknown":"field"}
    """.trimIndent()

    @Test
    fun `a pattern matches a whole name, with a star for any run of characters`() {
        assertTrue(ReleaseAssets.matches("SourceVR-0.1.28.apk", "SourceVR-0*.apk"))
        assertFalse("the Pico build is not the default one", ReleaseAssets.matches("SourceVR-pico-0.1.28.apk", "SourceVR-0*.apk"))
        assertFalse("a part of a name is not enough", ReleaseAssets.matches("xSourceVR-0.1.28.apk", "SourceVR-0*.apk"))
        assertTrue(ReleaseAssets.matches("SOURCEVR-1.APK", "sourcevr-*.apk"))
        assertFalse("a dot is a dot", ReleaseAssets.matches("SourceVR-0x1.28apk", "SourceVR-0.1.28.apk"))
    }

    @Test
    fun `the asset a pattern names is chosen with its fingerprint when there is one`() {
        val asset = ReleaseAssets.select(release, "SourceVR-0*.apk")!!
        assertEquals("SourceVR-0.1.28.apk", asset.name)
        assertEquals("https://example.org/a.apk", asset.url)
        assertEquals(sha, asset.sha256)
        assertEquals("v1.2", asset.tag)
        assertNull(ReleaseAssets.select(release, "SourceVR-pico-*.apk")!!.sha256)
    }

    @Test
    fun `no match or several matches is no choice at all`() {
        assertNull(ReleaseAssets.select(release, "nothing-*.apk"))
        assertNull("two assets match: it would be a guess", ReleaseAssets.select(release, "SourceVR*.apk"))
    }

    @Test
    fun `a draft release, or an answer that is not a release, gives nothing`() {
        assertNull(ReleaseAssets.select(release.replace("\"draft\":false", "\"draft\":true"), "SourceVR-0*.apk"))
        assertNull(ReleaseAssets.select("{\"message\":\"Not Found\"}", "*.apk"))
        assertNull(ReleaseAssets.select("not json", "*.apk"))
    }

    private fun entry(tag: String, published: String, pre: Boolean, vararg names: String, draft: Boolean = false) =
        """{"tag_name":"$tag","draft":$draft,"prerelease":$pre,"published_at":${if (published.isEmpty()) "null" else "\"$published\""},"assets":[${names.joinToString(",") { """{"name":"$it","browser_download_url":"https://example.org/$tag/$it"}""" }}]}"""

    @Test
    fun `the newest full release that has the app is taken, whatever comes after it`() {
        val list = listOf(
            entry("v4", "2026-04-01T00:00:00Z", true, "game.apk"), entry("other", "2026-03-01T00:00:00Z", false, "another.apk"),
            entry("v1", "2026-01-01T00:00:00Z", false, "game.apk"), entry("v2", "2026-02-01T00:00:00Z", false, "game.apk"),
            entry("v5", "", false, "game.apk", draft = true),
        ).joinToString(",", "[", "]")
        val asset = ReleaseAssets.selectFromList(list, "game*.apk")!!
        assertEquals("v2", asset.tag)
        assertFalse(asset.isPreRelease)
    }

    @Test
    fun `a pre-release is taken when there is nothing else, and is said to be one`() {
        val list = listOf(entry("b1", "2026-01-01T00:00:00Z", true, "game.apk"), entry("b2", "2026-02-01T00:00:00Z", true, "game.apk")).joinToString(",", "[", "]")
        val asset = ReleaseAssets.selectFromList(list, "game.apk")!!
        assertEquals("b2", asset.tag)
        assertTrue(asset.isPreRelease)
    }

    @Test
    fun `a release with two files that match is no guess, and a list that is not one gives nothing`() {
        assertNull(ReleaseAssets.selectFromList("[" + entry("a", "2026-01-01T00:00:00Z", false, "game-1.apk", "game-2.apk") + "]", "game*.apk"))
        assertNull(ReleaseAssets.selectFromList("[]", "*.apk"))
        assertNull(ReleaseAssets.selectFromList("{\"message\":\"rate limit\"}", "*.apk"))
    }

    @Test
    fun `a file whose name is a path is not taken`() {
        val list = "[" + entry("a", "2026-01-01T00:00:00Z", false, "../../game.apk") + "]"
        assertNull(ReleaseAssets.selectFromList(list, "*.apk"))
    }
}
