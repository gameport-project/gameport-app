package app.gameport.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How steadily a run of a game went, as the hook of GamePort counted it: the seconds that count (the session in focus, after its first minute), how many of them held the frame rate the screen
 * asked for, and that frame rate. It goes to the project with the answer only when the player agrees, after seeing it; nothing in it says who played, or what.
 */
@Serializable
data class Steadiness(val seconds: Int, val held: Int, val target: Int, val figures: RunFigures? = null) {
    /** The share of the counted seconds that held the frame rate, from 0 to 100. */
    val percent: Int get() = if (seconds > 0) held * 100 / seconds else 0

    /** What the relay takes: enough play to say, and numbers that fit together. */
    val usable: Boolean get() = seconds >= MIN_SECONDS && held in 0..seconds && target in MIN_TARGET..MAX_TARGET

    /** Written as three numbers separated by spaces, to be kept between two runs of GamePort (the [figures] are taken when the player answers, not kept here). */
    fun write(): String = "$seconds $held $target"

    companion object {
        /** Under this much play the figure says too little (the relay asks for the same). */
        const val MIN_SECONDS = 180
        private const val MIN_TARGET = 24
        private const val MAX_TARGET = 240

        /** What [write] made, or null when the text is not three numbers. */
        fun parse(text: String?): Steadiness? {
            val parts = text?.trim()?.split(' ')?.mapNotNull { it.toIntOrNull() } ?: return null
            return if (parts.size == 3) Steadiness(parts[0], parts[1], parts[2]) else null
        }
    }
}

/**
 * What the run measured, sent next to [Steadiness] under the same agreement of the player: the image the game drew and the one GamePort asked for, the frame rate, the memory, how long the
 * start took, and the kind of device it ran on (chip, memory, system build). It tells the project what a resolution or a device does to a game; nothing in it says who played, or what.
 * A number that is not known is 0 or negative and is left out of the message.
 */
@Serializable
data class RunFigures(
    val soc: String = "",
    val ramMb: Int = 0,
    val osBuild: String = "",
    /**
     * "default" (GamePort asked for no size), "custom" (the player chose one), "optimizer" (a tool of the device set the image), or empty when it is not known. The choices of a run (this, the
     * percentage and the sharpening) are kept under names of their own: answers kept by a version that read them from the settings of the moment carry the earlier names, which are not read.
     */
    @SerialName("runSizeMode") val sizeMode: String = "",
    @SerialName("runSizePercent") val sizePercent: Int = 0,
    val drawnWidth: Int = 0,
    val drawnHeight: Int = 0,
    val givenWidth: Int = 0,
    val givenHeight: Int = 0,
    val recommendedWidth: Int = 0,
    val recommendedHeight: Int = 0,
    val fpsMedian: Int = 0,
    val fpsLow: Int = 0,
    val fpsTarget: Int = 0,
    val fpsSamples: Int = 0,
    val slowestStretch: Int = 0,
    val peakMb: Int = 0,
    val minFreeMb: Int = 0,
    val startupSeconds: Int = -1,
    val runSeconds: Int = 0,
    /** The sharpening of the run ([RunChoices.sharpeningOfRun]), empty where none is offered or it is not known. */
    @SerialName("runSharpening") val sharpening: String = "",
    /** The part of the view GamePort's own sharpening covered, as a percentage; 0 where it did not sharpen. */
    @SerialName("runSharpenArea") val sharpenArea: Int = 0,
    /** Whether the game uses space warp: it hands over half of the frames the screen shows, so its frame rate is read against half of the rate asked for. */
    val spaceWarp: Boolean = false,
    /** The Vulkan driver of the run and its version ([RunChoices.gpuInUse]), empty when not known. */
    @SerialName("runDriver") val driver: String = "",
    @SerialName("runDriverVersion") val driverVersion: String = "",
) {
    companion object {
        /**
         * The figures of a run, with what the device adds to them. [choices] is what the run was started with, null when that is not known: only what was measured is then said, and a size the
         * layer gave the game is a choice of the player.
         */
        fun of(stats: RunStats, choices: RunChoices?, soc: String, ramMb: Long, osBuild: String, runSeconds: Int): RunFigures {
            val (mode, percent) = choices?.size(stats) ?: ((if (stats.givenImage != null) "custom" else "") to 0)
            return RunFigures(
                soc = soc, ramMb = ramMb.coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), osBuild = choices?.systemBuild?.ifEmpty { null } ?: osBuild,
                sizeMode = mode, sizePercent = percent,
                drawnWidth = stats.imageWidth, drawnHeight = stats.imageHeight,
                givenWidth = stats.givenWidth.coerceAtLeast(0), givenHeight = stats.givenHeight.coerceAtLeast(0),
                recommendedWidth = stats.recommendedWidth, recommendedHeight = stats.recommendedHeight,
                fpsMedian = stats.fpsMedian, fpsLow = stats.fpsLowTenth, fpsTarget = stats.fpsTarget, fpsSamples = stats.fpsSamples,
                slowestStretch = stats.slowestStretch, peakMb = stats.peakMemoryMb, minFreeMb = stats.minFreeMb,
                startupSeconds = stats.startupSeconds, runSeconds = runSeconds,
                sharpening = choices?.sharpeningOfRun.orEmpty(), sharpenArea = choices?.sharpenAreaOfRun ?: 0, spaceWarp = stats.usesSpaceWarp,
                driver = choices?.gpuInUse.orEmpty(), driverVersion = choices?.takeIf { it.gpuInUse.isNotEmpty() }?.gpuVersion.orEmpty(),
            )
        }
    }
}
