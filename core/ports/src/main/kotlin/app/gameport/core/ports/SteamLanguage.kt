package app.gameport.core.ports

/**
 * Steam's name for a language, as the depots of a game that hold the voices of one language call it. The base depots hold English most often:
 * English, and a language Steam has no name for here, is null. A game that has a depot for English is seen to by [DepotChoice].
 */
object SteamLanguage {
    private val names = mapOf(
        "fr" to "french", "de" to "german", "es" to "spanish", "it" to "italian", "ru" to "russian", "ko" to "koreana", "ja" to "japanese",
        "zh" to "schinese", "pt" to "portuguese", "pl" to "polish", "nl" to "dutch", "tr" to "turkish", "cs" to "czech", "hu" to "hungarian",
        "sv" to "swedish", "da" to "danish", "fi" to "finnish", "no" to "norwegian", "nb" to "norwegian", "uk" to "ukrainian", "el" to "greek",
    )

    fun of(language: String): String? = names[language.lowercase()]

    /** The language the voices are downloaded in: the one the player chose, or the device's when they left it automatic. English has no depot of its own. */
    fun chosen(setting: String, deviceLanguage: String): String? = when (setting) {
        "auto", "" -> of(deviceLanguage)
        "english" -> null
        else -> setting
    }

    /** The languages offered to choose from, each in its own name: Steam's name for it, and how it is written. */
    val offered: List<Pair<String, String>> = listOf(
        "english" to "English", "french" to "Français", "german" to "Deutsch", "spanish" to "Español", "italian" to "Italiano",
        "portuguese" to "Português", "brazilian" to "Português (Brasil)", "russian" to "Русский", "polish" to "Polski", "koreana" to "한국어",
        "schinese" to "简体中文", "tchinese" to "繁體中文", "japanese" to "日本語", "turkish" to "Türkçe", "dutch" to "Nederlands",
        "czech" to "Čeština", "hungarian" to "Magyar", "swedish" to "Svenska", "ukrainian" to "Українська",
    )
}
