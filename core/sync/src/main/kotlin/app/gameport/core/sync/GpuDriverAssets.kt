package app.gameport.core.sync

import android.content.Context
import android.util.Log
import app.gameport.core.model.GpuDriver
import app.gameport.core.model.GpuDrivers
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The files of the graphics drivers GamePort carries, taken out of its assets when a game is about to use one: the driver's library from its published archive, and libadrenotools'
 * two helper libraries. A game gets them into its own private files (the hook checks each against its checksum).
 */
@Singleton
class GpuDriverAssets @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val folder get() = File(context.cacheDir, "gpu")

    /** The files of [driver] as "name:sha256", the driver's library first; null when they cannot be had. */
    fun files(driver: GpuDriver): Array<String>? = runCatching {
        val hooks = HOOKS.map { name -> "$name:${context.assets.open("$HOOK_FOLDER/$name").use { sha256(it.readBytes()) }}" }
        (listOf("${driver.entry}:${driver.sha256}") + hooks).toTypedArray()
    }.onFailure { Log.w(TAG, "the files of ${driver.id} are not there", it) }.getOrNull()

    /** One file of the driver [id], taken out of the assets; null for a name that is not one of them, or a file that is not the expected one. */
    @Synchronized
    fun file(id: String, name: String): File? = runCatching {
        val driver = GpuDrivers.byId(id) ?: return null
        if (name != driver.entry && name !in HOOKS) return null
        val target = File(File(folder, driver.id), name)
        // The helpers change with GamePort: taken out again each time. The driver is pinned by its checksum.
        if (name == driver.entry && target.isFile && sha256(target.readBytes()) == driver.sha256) return target
        val content = if (name in HOOKS) context.assets.open("$HOOK_FOLDER/$name").use { it.readBytes() } else {
            val bytes = entry(driver.archive, name) ?: return null
            if (sha256(bytes) != driver.sha256) return null
            bytes
        }
        target.parentFile?.mkdirs()
        val part = File(target.path + ".part")
        part.writeBytes(content)
        if (part.renameTo(target)) target else null
    }.onFailure { Log.w(TAG, "$name of $id could not be taken out", it) }.getOrNull()

    private fun entry(archive: String, name: String): ByteArray? = ZipInputStream(context.assets.open(archive)).use { zip ->
        generateSequence { zip.nextEntry }.firstOrNull { it.name == name }?.let { zip.readBytes() }
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        const val TAG = "GPDriver"
        const val HOOK_FOLDER = "gpu/hooks"
        val HOOKS = listOf("libhook_impl.so", "libmain_hook.so")
    }
}
