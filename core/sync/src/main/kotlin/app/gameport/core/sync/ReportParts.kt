package app.gameport.core.sync

import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One text file of a report zip. */
internal fun ZipOutputStream.textEntry(name: String, text: String) {
    val bytes = text.toByteArray(Charsets.UTF_8)
    putNextEntry(ZipEntry(name))
    write(bytes)
    closeEntry()
}

/**
 * Makes one part of a report: when it cannot be made, a line says which part failed and with what kind of error (never the text of the error, which may hold a path), and the other
 * parts go on. One part that fails never costs the whole report.
 */
internal fun ZipOutputStream.safePart(name: String, block: () -> Unit) {
    runCatching(block).onFailure { failure -> runCatching { textEntry(name, "(failed: ${failure.javaClass.simpleName})") } }
}

/** The small files that native code writes for a report: the extra the hook hands over, and the report file it is kept as (ticket-trace from the Steam stand-in, frame-counters from the OpenXR layer; this run, then the run before). */
internal object NativeReportFiles {
    val FILES = listOf("ticketTrace" to "ticket-trace.txt", "ticketTracePrev" to "ticket-trace-prev.txt", "frameCounters" to "frame-counters.txt", "frameCountersPrev" to "frame-counters-prev.txt")
}
