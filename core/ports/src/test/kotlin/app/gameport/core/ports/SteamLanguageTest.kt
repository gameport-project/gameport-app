package app.gameport.core.ports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SteamLanguageTest {
    @Test
    fun `a language is named as Steam names it, English and the unknown have no depot of their own`() {
        assertEquals("french", SteamLanguage.of("fr"))
        assertEquals("schinese", SteamLanguage.of("zh"))
        assertEquals("koreana", SteamLanguage.of("KO"))
        assertNull(SteamLanguage.of("en"))
        assertNull(SteamLanguage.of("xx"))
    }
}
