package app.gameport.core.designsystem.component

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import coil3.size.Size
import coil3.transform.Transformation

/**
 * Blurs a small decoded picture once, when it is loaded, so that drawing it costs nothing more than any picture. Three passes of a box blur, which is very close to a
 * Gaussian blur. Meant for pictures a few hundred pixels wide.
 */
internal class BlurTransformation(private val radius: Int) : Transformation() {
    override val cacheKey: String = "blur-$radius"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val width = input.width
        val height = input.height
        var from = IntArray(width * height)
        input.getPixels(from, 0, width, 0, 0, width, height)
        var to = IntArray(width * height)
        repeat(PASSES) {
            boxBlur(from, to, lines = height, length = width, lineStep = width, step = 1, radius)
            boxBlur(to, from, lines = width, length = height, lineStep = 1, step = width, radius)
        }
        return createBitmap(width, height).apply { setPixels(from, 0, width, 0, 0, width, height) }
    }

    private companion object {
        const val PASSES = 3
    }
}

/** One direction of a box blur over opaque pixels: a running sum along each line, the edge pixel repeated beyond the ends. */
internal fun boxBlur(from: IntArray, to: IntArray, lines: Int, length: Int, lineStep: Int, step: Int, radius: Int) {
    val window = radius * 2 + 1
    for (line in 0 until lines) {
        val start = line * lineStep
        fun at(i: Int) = from[start + i.coerceIn(0, length - 1) * step]
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val p = at(i)
            r += p shr 16 and 0xFF
            g += p shr 8 and 0xFF
            b += p and 0xFF
        }
        for (i in 0 until length) {
            to[start + i * step] = -0x1000000 or (r / window shl 16) or (g / window shl 8) or (b / window)
            val entering = at(i + radius + 1)
            val leaving = at(i - radius)
            r += (entering shr 16 and 0xFF) - (leaving shr 16 and 0xFF)
            g += (entering shr 8 and 0xFF) - (leaving shr 8 and 0xFF)
            b += (entering and 0xFF) - (leaving and 0xFF)
        }
    }
}
