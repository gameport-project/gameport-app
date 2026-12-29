package app.gameport.core.sync

import java.io.File
import java.io.IOException

/** Writes [text] in the place of the file in one move: GamePort can be stopped at any moment while a game runs, and must find either the old text or the new one. */
internal fun File.writeWhole(text: String) {
    parentFile?.mkdirs()
    val aside = File("$path.tmp")
    aside.writeText(text)
    if (!aside.renameTo(this)) {
        aside.delete()
        throw IOException("could not put $name in place")
    }
}
