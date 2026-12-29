package app.gameport.core.install

import java.io.File

/**
 * What a download of Steam files shows, the same for a game and for the files of a port: whether it is checking what is already on the device
 * (and how far the check has read) or downloading (and how far), at what speed. The figure only moves forward and never reaches 100 % while it
 * runs, as that is for when it is done.
 *
 * Fed with what the downloader tells (its progress, or a negative number before it knows, and the bytes received from the network); [onWentBack]
 * is told when the downloader's figure goes back, to find out why.
 */
class DownloadMeter(bytesOnDisk: Long, private val onWentBack: (from: Float, to: Float) -> Unit = { _, _ -> }) {
    /** What to show now. [verifying] is true while the files already there are being checked. */
    data class Reading(val progress: Float, val bytesPerSecond: Long, val verifying: Boolean)

    private val resuming = bytesOnDisk > 0
    private val speed = SpeedMeter()
    private val check = VerifyingDetector(startVerifying = resuming)
    private val verification = VerificationProgress(bytesOnDisk)
    private var wentBack = false
    private var wasVerifying = resuming
    private var shownProgress = 0f
    private var reported = false

    /** What to show before the downloader has said anything: a resume says at once that it is checking. */
    val start: Reading = Reading(0f, 0L, resuming)

    fun update(progress: Float, received: Long): Reading {
        val verifying = check.update(received)
        if (verifying) {
            // Checking what is on the device: the figure is how far the check has read, not the download.
            wasVerifying = true
            return Reading(verification.fraction(), speed.update(received), true)
        }
        if (wasVerifying) {
            // Downloading begins: its figure starts again from what the downloader says, not from the end of the check.
            wasVerifying = false
            reported = false
            shownProgress = 0f
        }
        if (progress >= 0f) {
            val real = minOf(progress, MAX_WHILE_DOWNLOADING)
            if (!reported) {
                reported = true
                shownProgress = real
            } else {
                // A download only moves forward: a figure that goes back (a depot recounting what it has) is not shown.
                if (real < shownProgress - BACKWARDS_TOLERANCE && !wentBack) {
                    wentBack = true
                    onWentBack(shownProgress, real)
                }
                shownProgress = maxOf(shownProgress, real)
            }
        }
        return Reading(shownProgress, speed.update(received), false)
    }

    companion object {
        /** What a download folder holds of the game itself: not what GamePort and the downloader keep for themselves. */
        fun bytesOnDisk(directory: File): Long = directory.walkTopDown()
            .onEnter { it.name != "patched" && it.name != ".DepotDownloader" }
            .filter { it.isFile && !it.name.startsWith(".") }
            .sumOf { it.length() }
    }
}

/** The figure shown while a game downloads never reaches 100 %: that is for when it is done. */
private const val MAX_WHILE_DOWNLOADING = 0.99f

/** A recount smaller than this is noise. */
private const val BACKWARDS_TOLERANCE = 0.002f
