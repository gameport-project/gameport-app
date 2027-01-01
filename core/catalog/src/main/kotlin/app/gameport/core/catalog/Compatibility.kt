package app.gameport.core.catalog

/** How sure it is that a port runs on this device, from the most to the least. */
enum class Compatibility {
    /** Tried on this kind of device. */
    VERIFIED,

    /** The author says so; not tried here. */
    ANNOUNCED,

    /** The family of the device is listed but not its model. */
    MODEL_NOT_LISTED,

    /** Announced for other families of headsets only: it is shown and can be tried. */
    OTHER_FAMILY,

    /** Not for this device: another kind of device. */
    NOT_FOR_THIS_DEVICE,
}

object CompatibilityRules {
    /**
     * [platformId] is the id of the VR platform of the device ("meta", "pico", "openxr"), or null on a phone or a tablet; [model] is the model
     * of the device, as [app.gameport.core.model.DeviceModels] gives it: some Quests report the name of the first one. A headset sees the VR ports, a phone or a tablet the flat ones. An entry for "openxr" is for every headset.
     */
    fun assess(manifest: PortManifest, platformId: String?, model: String): Compatibility {
        val headset = platformId != null
        val wanted = if (headset) "vr" else "flat"
        if (wanted !in manifest.formFactors) return Compatibility.NOT_FOR_THIS_DEVICE
        // A flat port is not told apart by device family.
        if (!headset) return Compatibility.ANNOUNCED
        val family = manifest.compat.filter { it.family == platformId || it.family == "openxr" }
        if (family.isEmpty()) return Compatibility.OTHER_FAMILY
        val mine = normalize(model)
        val matching = family.filter { it.models.isEmpty() || it.models.any { listed -> normalize(listed) == mine } }
        if (matching.isEmpty()) return Compatibility.MODEL_NOT_LISTED
        return if (matching.any { it.level == "verified" }) Compatibility.VERIFIED else Compatibility.ANNOUNCED
    }

    private fun normalize(name: String) = name.lowercase().filter { it.isLetterOrDigit() }
}
