package app.gameport.core.install

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class OwnedDlcListTest {
    private val withFiles = listOf(10)

    @Test
    fun aCompleteAnswerGivesTheDlcTheAccountOwns() {
        val r = OwnedDlcList.of(withFiles, shop = listOf(20, 30), account = setOf(20, 99), last = null)
        assertEquals(listOf(10, 20), r.ids)
        assertTrue(r.complete)
    }

    @Test
    fun aRefundedDlcGoesWhenBothSourcesAnswer() {
        val r = OwnedDlcList.of(withFiles, shop = listOf(20, 30), account = setOf(30), last = listOf(20, 30))
        assertEquals(listOf(10, 30), r.ids)
    }

    @Test
    fun aShopThatDoesNotAnswerKeepsTheLastCompleteList() {
        val r = OwnedDlcList.of(withFiles, shop = null, account = setOf(20, 30), last = listOf(20, 30))
        assertEquals(listOf(10, 20, 30), r.ids)
        assertFalse(r.complete)
    }

    @Test
    fun aLibraryNotLoadedYetKeepsTheLastCompleteList() {
        val r = OwnedDlcList.of(withFiles, shop = listOf(20, 30), account = emptySet(), last = listOf(20))
        assertEquals(listOf(10, 20), r.ids)
        assertFalse(r.complete)
    }

    @Test
    fun withoutAnyReferenceOnlyTheDlcWithFilesGo() {
        assertEquals(withFiles, OwnedDlcList.of(withFiles, shop = null, account = emptySet(), last = null).ids)
    }
}
