package app.gameport.core.ports

import app.gameport.core.catalog.Destination
import app.gameport.core.catalog.ManifestValidator
import java.io.File

/** Where the files of a port are put, and whether GamePort needs the access to all files to put them there. */
data class PortDestination(val folder: File, val needsAllFilesAccess: Boolean) {
    companion object {
        /**
         * The folder for [destination] on the storage whose root is [storage], or null when the files are not placed by GamePort (the port copies
         * them itself, or the place is out of reach without a computer). The paths come from a manifest the validator already checked, and where they really lead is looked at
         * again here: strictly in the storage, never in a folder of the system or of another app.
         */
        fun resolve(destination: Destination?, packageName: String?, storage: File): PortDestination? {
            destination ?: return null
            val path = destination.path.orEmpty().trim('/')
            val found = when (destination.strategy) {
                "free-folder" -> PortDestination(File(storage, path.ifEmpty { "Download" }), needsAllFilesAccess = false)
                "obb-folder" -> packageName?.let { PortDestination(File(storage, "Android/obb/$it/$path".trimEnd('/')), needsAllFilesAccess = false) }
                "root-folder" -> path.takeIf { it.isNotEmpty() }?.let { PortDestination(File(storage, it), needsAllFilesAccess = true) }
                else -> null
            } ?: return null
            val root = storage.canonicalFile
            val real = found.folder.canonicalFile
            if (!real.path.startsWith(root.path + File.separator)) return null
            val from = real.path.removePrefix(root.path + File.separator).replace(File.separatorChar, '/')
            val allowed = if (destination.strategy == "obb-folder") (from + "/").startsWith("Android/obb/$packageName/") else ManifestValidator.isAllowedFolder(from)
            return found.takeIf { allowed }
        }
    }
}
