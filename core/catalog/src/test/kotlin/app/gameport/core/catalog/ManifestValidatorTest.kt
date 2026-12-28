package app.gameport.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManifestValidatorTest {
    private fun manifest(
        id: String = "some-port",
        schema: Int = 1,
        apk: ApkSpec = ApkSpec(ApkSource("github-release", "owner/repo"), "*.apk"),
        data: DataSpec? = null,
        review: Review = Review("draft"),
    ) = PortManifest(
        schemaVersion = schema, id = id, name = "Some port", category = "source-port", formFactors = listOf("vr"),
        compat = listOf(DeviceCompat("meta")), apk = apk, data = data, review = review,
    )

    @Test
    fun `an ordinary manifest has no problem`() {
        assertEquals(emptyList<String>(), ManifestValidator.problems(manifest()))
    }

    @Test
    fun `a schema version the app does not know is refused`() {
        assertTrue(ManifestValidator.problems(manifest(schema = 2)).any { "schema" in it })
    }

    @Test
    fun `an id that is not a slug is refused`() {
        assertTrue(ManifestValidator.problems(manifest(id = "../etc")).isNotEmpty())
        assertTrue(ManifestValidator.problems(manifest(id = "Has Capitals")).isNotEmpty())
    }

    @Test
    fun `a destination or a verified file that leaves its folder is refused`() {
        fun data(path: String) = DataSpec(destination = Destination("free-folder", path), verify = listOf(VerifyFile("a.txt")))
        assertTrue(ManifestValidator.problems(manifest(data = data("../outside"))).isNotEmpty())
        assertTrue(ManifestValidator.problems(manifest(data = data("/absolute"))).isNotEmpty())
        assertTrue(ManifestValidator.problems(manifest(data = data("a\\b"))).isNotEmpty())
        assertEquals(emptyList<String>(), ManifestValidator.problems(manifest(data = data("Download/Port/common"))))
        val verify = DataSpec(verify = listOf(VerifyFile("../x")))
        assertTrue(ManifestValidator.problems(manifest(data = verify)).isNotEmpty())
    }

    @Test
    fun `a root folder cannot be the data or the system area`() {
        fun root(path: String?) = manifest(data = DataSpec(destination = Destination("root-folder", path)))
        assertEquals(emptyList<String>(), ManifestValidator.problems(root("/Quake2Quest")))
        assertTrue(ManifestValidator.problems(root("/Android/data/com.other")).isNotEmpty())
        assertTrue(ManifestValidator.problems(root("/system/bin")).isNotEmpty())
        assertTrue(ManifestValidator.problems(root("/Quake2Quest/../Android")).isNotEmpty())
        assertTrue(ManifestValidator.problems(root("Quake2Quest")).isNotEmpty())
        assertTrue(ManifestValidator.problems(root(null)).isNotEmpty())
    }

    @Test
    fun `an APK source other than a release of a repository is refused`() {
        assertTrue(ManifestValidator.problems(manifest(apk = ApkSpec(ApkSource("url", "owner/repo"), "*.apk"))).isNotEmpty())
        assertTrue(ManifestValidator.problems(manifest(apk = ApkSpec(ApkSource("github-release", "not a repo"), "*.apk"))).isNotEmpty())
        assertTrue(ManifestValidator.problems(manifest(apk = ApkSpec(ApkSource("github-release", "o/r"), "../x.apk"))).isNotEmpty())
    }

    @Test
    fun `a fingerprint and a package name must have the right shape`() {
        val bad = ApkSpec(ApkSource("github-release", "o/r"), "*.apk", packageName = "not a package", signerSha256 = "abc")
        assertEquals(2, ManifestValidator.problems(manifest(apk = bad)).size)
    }

    @Test
    fun `data sources must be consistent`() {
        val twice = DataSpec(sources = listOf(DataSource("aa", "steam", appId = 1), DataSource("aa", "steam", appId = 2)))
        assertTrue(ManifestValidator.problems(manifest(data = twice)).any { "unique" in it })
        val noApp = DataSpec(sources = listOf(DataSource("aa", "steam")))
        assertTrue(ManifestValidator.problems(manifest(data = noApp)).any { "app id" in it })
        val unknown = DataSpec(sources = listOf(DataSource("aa", "steam", appId = 1, requires = listOf("zz"))), anyOf = listOf("qq"))
        assertEquals(2, ManifestValidator.problems(manifest(data = unknown)).size)
    }

    @Test
    fun `only a reviewed port with a package and a fingerprint can be installed`() {
        val sha = "a".repeat(64)
        val full = ApkSpec(ApkSource("github-release", "o/r"), "*.apk", packageName = "com.example.port", signerSha256 = sha)
        assertTrue(ManifestValidator.isInstallable(manifest(apk = full, review = Review("reviewed"))))
        assertFalse("a draft is not installed", ManifestValidator.isInstallable(manifest(apk = full)))
        assertFalse("no fingerprint, nothing is installed", ManifestValidator.isInstallable(manifest(apk = full.copy(signerSha256 = null), review = Review("reviewed"))))
        assertFalse(ManifestValidator.isInstallable(manifest(apk = full.copy(packageName = null), review = Review("reviewed"))))
    }

    @Test
    fun `an APK variant picks the asset of its family and the others keep the default`() {
        val apk = ApkSpec(ApkSource("github-release", "o/r"), "a-*.apk", variants = listOf(ApkVariant("pico", "a-pico-*.apk")))
        assertEquals("a-pico-*.apk", apk.assetPatternFor("pico"))
        assertEquals("a-*.apk", apk.assetPatternFor("meta"))
        assertEquals("a-*.apk", apk.assetPatternFor(null))
        assertTrue(ManifestValidator.problems(manifest(apk = apk.copy(variants = listOf(ApkVariant("nokia", "x.apk"))))).isNotEmpty())
    }

    @Test
    fun `a platform this version does not know does not cost the port`() {
        val data = DataSpec(sources = listOf(DataSource("rom", "user-file", platform = "neo-geo")))
        assertEquals(emptyList<String>(), ManifestValidator.problems(manifest(data = data)))
    }

    @Test
    fun `a folder can be dropped, and still not be sent elsewhere`() {
        fun renamed(to: String) = manifest(data = DataSpec(sources = listOf(DataSource("aa", "steam", appId = 1, rename = mapOf("baseq2" to to)))))
        assertEquals(emptyList<String>(), ManifestValidator.problems(renamed("")))
        assertTrue(ManifestValidator.problems(renamed("..")).isNotEmpty())
        assertTrue(ManifestValidator.problems(renamed("a/../../b")).isNotEmpty())
    }

    @Test
    fun `the size of a demo is a size`() {
        assertTrue(ManifestValidator.problems(manifest(data = DataSpec(verify = listOf(VerifyFile("a", listOf(0L)))))).isNotEmpty())
        assertEquals(emptyList<String>(), ManifestValidator.problems(manifest(data = DataSpec(verify = listOf(VerifyFile("a", listOf(5L)))))))
    }

    @Test
    fun `the id of a source names a folder, so it is a slug and nothing else`() {
        fun source(id: String) = ManifestValidator.problems(manifest(data = DataSpec(sources = listOf(DataSource(id, "user-file")))))
        for (id in listOf("../../../../../../DCIM", "..", ".", "", "a/b", "a\\b", "/abs", "A", "a.b", "steam\n", "é", "a".repeat(80))) assertTrue(id, source(id).any { "slug" in it })
        for (id in listOf("steam", "hl2", "own", "portal2", "game-1")) assertEquals(id, emptyList<String>(), source(id))
        for (id in listOf("..", "a/..", "some-port\n", "a.b", "")) assertTrue(id, ManifestValidator.problems(manifest(id = id)).isNotEmpty())
    }

    private fun placed(strategy: String, path: String?, packageName: String? = "com.example.port") = ManifestValidator.problems(
        manifest(apk = ApkSpec(ApkSource("github-release", "o/r"), "*.apk", packageName = packageName), data = DataSpec(destination = Destination(strategy, path))),
    )

    @Test
    fun `no kind of folder reaches the ones of the system, of the apps or of the player`() {
        val bad = listOf("Android/data/x", "android/obb/x", "ANDROID", "./Android/data/x", "a/../Android", "a//b", "a/", "Data/x", "DCIM", "dcim/Camera", "Pictures", "Music/x", "And\u200Broid/data/x", "Android /data", "Android./data", "x\ny", "")
        for (path in bad) {
            assertTrue("root /$path", placed("root-folder", "/$path").isNotEmpty())
            for (strategy in listOf("free-folder", "app-picker", "adb-only")) assertTrue("$strategy $path", placed(strategy, path).isNotEmpty())
        }
        for (path in listOf("//Android/data/x", "/./Android/data/x", "/", "/../x")) assertTrue(path, placed("root-folder", path).isNotEmpty())
        for (path in listOf("../com.other", "a/./b", "a//b")) assertTrue(path, placed("obb-folder", path).isNotEmpty())
    }

    @Test
    fun `the folders the ports use are allowed`() {
        for (path in listOf("/Quake2Quest", "/Download/FlatOut 2", "/Documents/HaloCE", "/Download", "/0AD", "/Download/STALKER-CoP")) assertEquals(path, emptyList<String>(), placed("root-folder", path))
        assertEquals(emptyList<String>(), placed("obb-folder", null))
        assertEquals(emptyList<String>(), placed("app-picker", null))
        assertEquals("its own folder, said to the player", emptyList<String>(), placed("adb-only", "Android/data/com.example.port/files"))
        assertTrue("the one of another app", placed("adb-only", "Android/data/com.example.portal/files").isNotEmpty())
        assertTrue(placed("adb-only", "Android/data/com.example.port/files", packageName = null).isNotEmpty())
    }

    @Test
    fun `a path with an empty part, a dot or a control character is refused everywhere`() {
        for (path in listOf("./a", "a/.", "a//b", "a/", "a\tb", "a\nb")) {
            assertFalse(path, ManifestValidator.isConfinedRelative(path))
            assertTrue(path, ManifestValidator.problems(manifest(data = DataSpec(verify = listOf(VerifyFile(path))))).isNotEmpty())
        }
        assertTrue(ManifestValidator.problems(manifest(apk = ApkSpec(ApkSource("github-release", "../.."), "*.apk"))).isNotEmpty())
    }
}
