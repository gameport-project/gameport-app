package app.gameport.core.model

/** The name shown for a device that is none of the kinds GamePort names (Quest, Pico, phone, tablet): an Android XR headset, another OpenXR one. */
object DeviceNames {
    /** Model codes that say nothing to a player, with the name the maker sells them under. */
    private val KNOWN = mapOf("SM-I610" to "Samsung Galaxy XR")

    fun of(manufacturer: String, model: String): String {
        KNOWN[model]?.let { return it }
        val maker = manufacturer.trim().replaceFirstChar { it.uppercase() }
        return if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model".trim()
    }
}
