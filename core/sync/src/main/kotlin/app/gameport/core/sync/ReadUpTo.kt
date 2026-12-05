package app.gameport.core.sync

import java.io.InputStream

/** The first [limit] bytes of the stream, or all of it when it is shorter. `InputStream.readNBytes` only exists from Android 13: older devices lost what was read with it. */
internal fun InputStream.readUpTo(limit: Int): ByteArray {
    val buffer = ByteArray(limit)
    var read = 0
    while (read < limit) {
        val count = read(buffer, read, limit - read)
        if (count < 0) break
        read += count
    }
    return if (read == limit) buffer else buffer.copyOf(read)
}
