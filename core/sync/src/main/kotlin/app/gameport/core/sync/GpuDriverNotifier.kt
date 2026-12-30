package app.gameport.core.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import app.gameport.core.model.GpuDrivers
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Tells the player that a game did not start with the graphics driver chosen for it, and that it is back on the device's own. */
@Singleton
class GpuDriverNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notifications: app.gameport.core.install.GamePortNotifications,
) {
    fun reverted(appId: Int, packageName: String, id: String) {
        runCatching {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!manager.areNotificationsEnabled()) return
            manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.gpu_driver_channel), NotificationManager.IMPORTANCE_HIGH))
            val game = context.packageManager.run { getApplicationLabel(getApplicationInfo(packageName, 0)).toString() }
            val notification = notifications.builder(CHANNEL, R.drawable.ic_alert_bell, headsUp = true)
                .setContentTitle(context.getString(R.string.gpu_driver_reverted_title))
                .setContentText(context.getString(R.string.gpu_driver_reverted_text, game, GpuDrivers.byId(id)?.name ?: id))
                .setAutoCancel(true)
                .build()
            manager.notify(TAG, appId, notification)
        }.onFailure { Log.w(TAG, "the notification could not be shown", it) }
    }

    private companion object {
        const val TAG = "GPDriver"
        const val CHANNEL = "gpu_driver"
    }
}
