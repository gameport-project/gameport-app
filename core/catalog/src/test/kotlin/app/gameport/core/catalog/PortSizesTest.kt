package app.gameport.core.catalog

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PortSizesTest {
    @get:Rule val folder = TemporaryFolder()

    private class Net(var answer: CatalogAnswer) : CatalogTransport {
        var asked = 0
        override suspend fun get(path: String, etag: String?): CatalogAnswer = answer.also { asked++ }
    }

    private val published = CatalogAnswer.Body("""{"schemaVersion":1,"sizes":{"one":{"a-*.apk":42}}}""", null)

    @Test
    fun `the size is the one of the port and of its file, and the catalog is asked once`() = runBlocking {
        val net = Net(published)
        val sizes = PortSizes(File(folder.root, "sizes.json"), net) { 1_000_000L }
        assertEquals(42L, sizes.appSize("one", "a-*.apk"))
        assertNull(sizes.appSize("one", "b.apk"))
        assertNull(sizes.appSize("two", "a-*.apk"))
        assertEquals(1, net.asked)
    }

    @Test
    fun `without the file there is no size`() = runBlocking {
        val sizes = PortSizes(File(folder.root, "sizes.json"), Net(CatalogAnswer.Missing)) { 1_000_000L }
        assertNull(sizes.appSize("one", "a-*.apk"))
    }
}
