package app.gameport.core.install

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Asks for the access GamePort needs to place the expansion files of a game (see [SharedStorageAccess]). */
object ExpansionStorageAccess {
    private fun appIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply { data = Uri.parse("package:${context.packageName}") }

    private fun generalIntent(): Intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)

    /** True when there is something to ask: not once the permission is given, where it is a permission. */
    fun offered(context: Context): Boolean = !SharedStorageAccess.usesPermission() || !SharedStorageAccess.granted(context)

    /** True when the system has a way to give the access: its window for the permission, or its page. */
    fun canAsk(context: Context): Boolean = SharedStorageAccess.usesPermission() || settingsPageExists(context)

    private fun settingsPageExists(context: Context): Boolean =
        appIntent(context).resolveActivity(context.packageManager) != null || generalIntent().resolveActivity(context.packageManager) != null

    /**
     * Opens the page; nothing happens (and nothing crashes) on a device that has none. On Android 10 and earlier, the system's window asks for the permission, and once
     * it does not show it any more, GamePort's own page of the settings opens.
     */
    fun openSettings(context: Context) {
        if (SharedStorageAccess.usesPermission()) return askForPermission(context)
        val opened = runCatching { context.startActivity(appIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!opened) runCatching { context.startActivity(generalIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun askForPermission(context: Context) {
        val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
        val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (activity != null && activity.shouldShowRequestPermissionRationale(permission)) {
            activity.requestPermissions(arrayOf(permission), REQUEST_STORAGE)
            return
        }
        val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private const val REQUEST_STORAGE = 2
}
