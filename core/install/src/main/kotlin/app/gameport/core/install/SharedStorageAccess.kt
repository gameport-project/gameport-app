package app.gameport.core.install

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment

/**
 * GamePort's own access to the shared storage of the device, which the expansion files of a game need. Android 11 and later give it with the access to all files; Android 10
 * and earlier with the storage permission, under the storage of before (`requestLegacyExternalStorage`).
 */
object SharedStorageAccess {
    /** True where the access is a permission asked by the system's window, not a page of the settings. */
    fun usesPermission(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk < Build.VERSION_CODES.R

    /** [permissionGranted] is read where the permission is what counts, [managesAllFiles] elsewhere: neither exists on the other versions. */
    internal fun granted(sdk: Int, permissionGranted: () -> Boolean, managesAllFiles: () -> Boolean): Boolean =
        if (usesPermission(sdk)) permissionGranted() else managesAllFiles()

    fun granted(context: Context): Boolean = granted(
        Build.VERSION.SDK_INT,
        { context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED },
        // The version is checked again here for Android Lint, which does not follow [usesPermission].
        { Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager() },
    )
}
