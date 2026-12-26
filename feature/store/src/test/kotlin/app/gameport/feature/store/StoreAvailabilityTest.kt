package app.gameport.feature.store

import app.gameport.core.model.AndroidApp
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoreAvailabilityTest {
    private fun app(id: Int, reason: String? = null, delisted: String? = "2026-12-20", installable: Boolean = false) =
        AndroidApp(appid = id, name = "App $id", android = "ready", installable = installable, delisted = delisted, delistedReason = reason)

    @Test
    fun `a withdrawn game says what is gone`() {
        assertEquals(R.string.store_chip_gone_store to R.string.storegame_gone_store, app(1, "store").let { it.unavailableChip() to it.unavailableLabel() })
        assertEquals(R.string.store_chip_gone_android to R.string.storegame_gone_android, app(1, "android").let { it.unavailableChip() to it.unavailableLabel() })
        assertEquals(R.string.store_chip_gone_both to R.string.storegame_gone_both, app(1, "both").let { it.unavailableChip() to it.unavailableLabel() })
        assertEquals(R.string.store_chip_gone to R.string.storegame_gone, app(1).let { it.unavailableChip() to it.unavailableLabel() })
    }

    @Test
    fun `the way to the store page goes with the page`() {
        assertEquals(listOf(false, false, true, true), listOf("store", "both", "android", null).map { app(1, it).hasStorePage })
        assertEquals(true, app(1, delisted = null).hasStorePage)
    }

    @Test
    fun `only a game announced ahead of its Android version is to come`() {
        val coming = app(1, delisted = null)
        assertEquals(R.string.store_chip_future to R.string.storegame_future, coming.unavailableChip() to coming.unavailableLabel())
        val installable = app(2, delisted = null, installable = true)
        assertNull(installable.unavailableChip())
        assertNull(installable.unavailableLabel())
    }

    @Test
    fun `a withdrawn game is in the whole list and not among those to come`() {
        val apps = listOf(app(1, delisted = null), app(2, "store"), app(3), app(4, delisted = null, installable = true))
        fun ids(vararg filters: StoreFilter) = storeList(apps, "", StoreFilters(quick = filters.toSet()), emptySet(), LocalDate.of(2026, 12, 26), vrDevice = true).map { it.appid }
        assertEquals(listOf(1), ids(StoreFilter.FUTURE))
        assertEquals(listOf(4), ids(StoreFilter.INSTALLABLE))
        assertEquals(listOf(1, 2, 3, 4), ids())
    }
}
