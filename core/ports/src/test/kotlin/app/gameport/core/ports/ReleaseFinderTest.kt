package app.gameport.core.ports

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseFinderTest {
    private fun release(tag: String, published: String, vararg names: String, pre: Boolean = false) =
        """{"tag_name":"$tag","prerelease":$pre,"published_at":"$published","assets":[${names.joinToString(",") { """{"name":"$it","browser_download_url":"https://example.org/$tag/$it"}""" }}]}"""

    /** QuestSam as it is published: its latest release only has the Pico build. */
    private val sam = listOf(
        release("pico-test", "2026-10-17T09:41:11Z", "SeriousSamAndroid-v1.04.0-pico-release.apk"),
        release("b004", "2026-09-20T16:39:29Z", "questsam.apk"), release("b003", "2026-09-12T20:41:26Z", "questsam.apk"),
        release("b001", "2026-09-08T01:56:13Z", "QuestSam.apk"),
    )

    /** QuestCarnage: releases with only the Windows build are in between. */
    private val carnage = listOf(
        release("pico-test", "2026-10-17T10:03:27Z", "QuestCarnage-PICO4-release.apk"), release("b004", "2026-09-24T22:13:18Z", "PCVRCarnage.zip"),
        release("b003", "2026-09-17T20:30:08Z", "QuestCarnage-Meta-Quest-release.apk"), release("b002", "2026-09-16T23:11:52Z", "PCVRCarnage.zip"),
        release("b001", "2026-09-15T19:22:27Z", "PCVRCarnage-Windows-x64-release.zip", "QuestCarnage-Meta-Quest-release.apk"),
    )

    private val asked = mutableListOf<String>()
    private var listOnly = false

    private fun find(releases: List<String>, pattern: String, answer: (String) -> String? = { null }): ReleaseLookup = runBlocking {
        ReleaseFinder { url ->
            asked += url.substringAfter("/repos/o/r/releases").substringBefore('?')
            answer(url) ?: if (url.endsWith("/latest")) releases.firstOrNull { "\"prerelease\":false" in it } ?: throw HttpError(404) else releases.joinToString(",", "[", "]")
        }.find("o/r", pattern, listOnly) { listOnly = it }
    }

    private fun tag(found: ReleaseLookup) = (found as ReleaseLookup.Found).asset.tag

    @Test
    fun `the Quest build is found behind a latest release that only has the Pico one`() {
        assertEquals("b004", tag(find(sam, "questsam.apk")))
        assertEquals("b003", tag(find(carnage, "QuestCarnage-Meta-Quest-release.apk")))
    }

    @Test
    fun `the Pico build comes from the latest release, in one request`() {
        assertEquals("pico-test", tag(find(sam, "SeriousSamAndroid-v*-pico-release.apk")))
        assertEquals(listOf("/latest"), asked)
    }

    @Test
    fun `two requests the first time, one after`() {
        find(sam, "questsam.apk")
        assertEquals(listOf("/latest", ""), asked)
        asked.clear()
        assertEquals("b004", tag(find(sam, "questsam.apk")))
        assertEquals(listOf(""), asked)
    }

    @Test
    fun `a project with only pre-releases gives its newest, said to be one`() {
        val found = find(listOf(release("b2", "2026-02-01T00:00:00Z", "a.apk", pre = true), release("b1", "2026-01-01T00:00:00Z", "a.apk", pre = true)), "a.apk")
        assertEquals("b2", tag(found))
        assertTrue((found as ReleaseLookup.Found).asset.isPreRelease)
    }

    @Test
    fun `no app, too many requests and no network are told apart`() {
        assertEquals(ReleaseLookup.None, find(sam, "other.apk"))
        assertEquals(ReleaseLookup.Limited, find(sam, "questsam.apk") { throw HttpError(403) })
        assertEquals(ReleaseLookup.None, find(sam, "questsam.apk") { throw HttpError(404) })
        assertEquals(ReleaseLookup.Offline, find(sam, "questsam.apk") { throw HttpError(502) })
        assertEquals(ReleaseLookup.Offline, find(sam, "questsam.apk") { throw IOException("cut") })
    }
}
