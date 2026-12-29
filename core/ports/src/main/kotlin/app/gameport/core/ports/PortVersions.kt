package app.gameport.core.ports

/**
 * The version to announce for a newer app of a port, from the tag of its release, or null when the tag does not say one: a tag with no figure in it (`latest`, `nightly`) is
 * not a version, and the one already installed, published again, would read as if nothing was newer.
 */
fun availableVersion(tag: String?, installed: String?): String? {
    val version = tag?.trim()?.let { if (it.length > 1 && it[0] in "vV" && it[1].isDigit()) it.drop(1) else it } ?: return null
    if (version.none(Char::isDigit)) return null
    return version.takeIf { it != installed?.trim()?.removePrefix("v") }
}
