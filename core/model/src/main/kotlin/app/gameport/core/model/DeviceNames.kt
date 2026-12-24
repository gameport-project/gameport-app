package app.gameport.core.model

/** The name shown for the device in hand when its kind does not say which it is: a Samsung headset, another OpenXR one. */
object DeviceNames {
    /** Model codes that say nothing to a player, with the name the maker sells them under. */
    private val KNOWN = mapOf("SM-I610" to "Samsung Galaxy XR", "VIVE XR Series" to "HTC Vive XR Elite", "PFDM MR" to "Play For Dream MR")

    fun of(manufacturer: String, model: String): String {
        KNOWN[model]?.let { return it }
        val maker = manufacturer.trim().replaceFirstChar { it.uppercase() }
        return if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model".trim()
    }
}
