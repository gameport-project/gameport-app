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
        val twice = DataSpec(sources = listOf(DataSource("a", "steam", appId = 1), DataSource("a", "steam", appId = 2)))
        assertTrue(ManifestValidator.problems(manifest(data = twice)).any { "unique" in it })
        val noApp = DataSpec(sources = listOf(DataSource("a", "steam")))
        assertTrue(ManifestValidator.problems(manifest(data = noApp)).any { "app id" in it })
        val unknown = DataSpec(sources = listOf(DataSource("a", "steam", appId = 1, requires = listOf("zz"))), anyOf = listOf("qq"))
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
}
