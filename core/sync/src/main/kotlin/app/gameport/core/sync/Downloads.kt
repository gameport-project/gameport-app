package app.gameport.core.sync

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.OutputStream

/** Saves a zip named [name] in the Downloads of the device, written straight to the file by [write]. Null when it could not be, with nothing left behind. */
internal fun Context.saveZipToDownloads(name: String, write: (OutputStream) -> Unit): Uri? {
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, "application/zip")
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
    return try {
        checkNotNull(contentResolver.openOutputStream(uri)).use(write)
        contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        uri
    } catch (e: Exception) {
        contentResolver.delete(uri, null, null)
        null
    }
}
