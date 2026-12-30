package app.gameport.core.model

import app.gameport.core.model.vr.PicoPlatform

/**
 * A Vulkan driver GamePort carries, that a game can be started with in place of the device's own. The list is short and picked by hand; each entry names the exact file it is
 * ([archive], [sha256]), where it was published ([origin]) and its licence. Adding one is adding its archive to core/sync/src/main/assets/gpu and a line here.
 */
data class GpuDriver(
    val id: String,
    val name: String,
    /** The archive in GamePort's assets, as published, and the driver library in it. */
    val archive: String,
    val entry: String,
    /** The checksum of the library once taken out of the archive. */
    val sha256: String,
    val origin: String,
    val licence: String,
    /** The settings the driver is started with (TU_DEBUG for Turnip): what keeps its images small enough for the runtime of a Pico. Changing them needs no new patch of the games. */
    val debug: String = "",
    /**
     * What the games' layer does for this driver, comma separated. "fences": it stays inside vkGetFenceStatus instead of answering at once, and the layer answers for it
     * (gpu_fence.h; not for a build that has Mesa's fix). "density": it does not read the runtime's foveation map right, and the game is given one made on it (gpu_density.h).
     */
    val quirks: String = "",
)

object GpuDrivers {
    /** No choice of the player: the driver recommended for the game on this device, else the device's own. */
    const val AUTOMATIC = ""

    /** The player's choice of the device's own driver; also what a rule says for it. */
    const val DEVICE = "device"

    val TURNIP_26_3_R9 = GpuDriver(
        id = "turnip-26.3.0-r9",
        name = "Turnip 26.3.0 R9",
        archive = "gpu/turnip-26.3.0-r9.zip",
        entry = "libvulkan_freedreno.so",
        sha256 = "07d1f4bdd5985527fb03c751f3c589fd8e1a7c5e7cc5b00c8a92b163509009a1",
        origin = "https://github.com/The412Banner/Banners-Turnip/releases/tag/v26.3.0-20260821-r9",
        licence = "Mesa (MIT)",
        // nolrz: the depth image of frame synthesis is otherwise too large for the runtime of a Pico.
        debug = "nolrz",
        quirks = "fences,density",
    )

    val DD_1_4_0 = GpuDriver(
        id = "dd-turnip-1.4.0",
        name = "DD-Turnip 1.4.0",
        archive = "gpu/dd-turnip-1.4.0.zip",
        entry = "libvulkan_freedreno.so",
        sha256 = "af9a168558ad6b61df0bcf3569abd6cf7044dac48ea3542146fc2ab9d161a84c",
        origin = "https://github.com/Droid-Deck/Drivers/releases/tag/DD-Turnip-v1.4.0",
        licence = "Mesa (MIT), DD-Turnip patches (GPL-3.0)",
        // The same settings and help as the R9: not run on a game yet.
        debug = "nolrz",
        quirks = "fences,density",
    )

    val DD_1_8_0 = GpuDriver(
        id = "dd-turnip-1.8.0",
        name = "DD-Turnip 1.8.0",
        archive = "gpu/dd-turnip-1.8.0.zip",
        entry = "libvulkan_freedreno.so",
        sha256 = "faed225f0cc8164c53201fc2eb73928366ea30943bd76187d64709616f8d4fd6",
        origin = "https://github.com/Droid-Deck/Drivers/releases/tag/DD-Turnip-v1.8.0",
        licence = "Mesa (MIT), DD-Turnip patches (GPL-3.0)",
        // The same settings and help as the R9: not run on a game yet.
        debug = "nolrz",
        quirks = "fences,density",
    )

    val PURPLE_T26 = GpuDriver(
        id = "turnip-purple-t26",
        name = "Turnip Purple T26",
        archive = "gpu/turnip-purple-t26.zip",
        entry = "vulkan.purple.so",
        sha256 = "77488fa487b6cf79f6ebcf0a9638243e615fb6f7113b7579720dce9ba737f8bf",
        origin = "Mr_Purple_666, as bundled by WinlatorXR",
        licence = "Mesa (MIT)",
        // The same settings and help as the R9: not run on a game yet.
        debug = "nolrz",
        quirks = "fences,density",
    )

    val ALL = listOf(TURNIP_26_3_R9, DD_1_4_0, DD_1_8_0, PURPLE_T26)

    fun byId(id: String?): GpuDriver? = ALL.firstOrNull { it.id == id }

    /** The choice is offered on every headset, whatever its brand: a driver it cannot use is given up after the first failed start. Not on a flat device. */
    fun offeredOn(platformId: String?): Boolean = platformId != null

    // As a Pico 4 Ultra names its model and product.
    private val PICO_4_ULTRA = setOf("A9210", "A921C", "A921D", "A921J", "A92U0", "A92Y0", "A94Y0", "Pico 4 Ultra", "PICO 4 Ultra", "sparrow")

    private fun isPico4Ultra(platformId: String?, model: String, product: String) = platformId == PicoPlatform.id && (model in PICO_4_ULTRA || product in PICO_4_ULTRA)

    /**
     * What Automatic gives a game on this device, null for the device's own driver. A rule of the developer's list ([rules], by model, product or family; see
     * [GameDefaultsList.gpuDrivers]) comes first, a model before a family. No rule is built in. A rule naming a driver this version does not carry is passed over. The driver
     * the game [failed] to start with is not taken again.
     */
    fun automatic(rules: Map<String, String>, platformId: String?, model: String, product: String, failed: String = ""): GpuDriver? {
        if (!offeredOn(platformId)) return null
        fun known(rule: String) = rule == DEVICE || byId(rule) != null
        fun ruleFor(vararg scopes: String?) = scopes.firstNotNullOfOrNull { scope -> rules.entries.firstOrNull { it.key.equals(scope, ignoreCase = true) && known(it.value) }?.value }
        // A Pico 4 Ultra is sold under several model numbers: the rule the console writes for it ("A9210") holds for all of them.
        val rule = ruleFor(model, product) ?: ruleFor("A9210".takeIf { isPico4Ultra(platformId, model, product) }) ?: ruleFor(platformId)
        return byId(rule)?.takeIf { it.id != failed }
    }

    /** The driver a game starts with, null for the device's own: the player's [choice] when there is one, else [automatic]. */
    fun resolve(choice: String, failed: String, rules: Map<String, String>, platformId: String?, model: String, product: String): GpuDriver? = when {
        !offeredOn(platformId) -> null
        choice == AUTOMATIC -> automatic(rules, platformId, model, product, failed)
        else -> byId(choice)
    }

    /**
     * The driver proposed for a device, only the one it was run on (the Pico 4 Ultra), null when the device's own is the one to keep. It is only a proposal: nothing changes unless the player picks it. [model] is the counted
     * model ([DeviceModels]), [product] the name of the product.
     */
    fun suggested(platformId: String?, model: String, product: String): GpuDriver? =
        TURNIP_26_3_R9.takeIf { isPico4Ultra(platformId, model, product) }
}
