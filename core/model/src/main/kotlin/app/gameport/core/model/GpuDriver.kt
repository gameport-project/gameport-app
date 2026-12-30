package app.gameport.core.model

import app.gameport.core.model.vr.MetaQuestPlatform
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
    /** The device's own driver: no choice. */
    const val DEVICE = ""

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

    val ALL = listOf(TURNIP_26_3_R9)

    fun byId(id: String?): GpuDriver? = ALL.firstOrNull { it.id == id }

    /** The choice is offered where the graphics chip is an Adreno GamePort knows: a Quest or a Pico. */
    fun offeredOn(platformId: String?): Boolean = platformId == MetaQuestPlatform.id || platformId == PicoPlatform.id

    // As a Pico 4 Ultra names its model and product.
    private val PICO_4_ULTRA = setOf("A9210", "A921C", "A921D", "A921J", "A92U0", "A92Y0", "A94Y0", "Pico 4 Ultra", "PICO 4 Ultra", "sparrow")

    /**
     * The driver proposed for a device, only the one it was run on (the Pico 4 Ultra), null when the device's own is the one to keep. It is only a proposal: nothing changes unless the player picks it. [model] is the counted
     * model ([DeviceModels]), [product] the name of the product.
     */
    fun suggested(platformId: String?, model: String, product: String): GpuDriver? =
        TURNIP_26_3_R9.takeIf { platformId == PicoPlatform.id && (model in PICO_4_ULTRA || product in PICO_4_ULTRA) }
}
