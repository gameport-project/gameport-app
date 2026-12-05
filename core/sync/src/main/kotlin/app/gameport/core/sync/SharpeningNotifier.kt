package app.gameport.core.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Tells the player, once, that GamePort stopped its own sharpening in a game because it cost it too many frames a second. */
@Singleton
class SharpeningNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notifications: app.gameport.core.install.GamePortNotifications,
) {
    fun stopped(appId: Int, packageName: String) {
        runCatching {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!manager.areNotificationsEnabled()) return
            manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.sharpening_channel), NotificationManager.IMPORTANCE_HIGH))
            val game = context.packageManager.run { getApplicationLabel(getApplicationInfo(packageName, 0)).toString() }
            val notification = notifications.builder(CHANNEL, R.drawable.ic_alert_bell, headsUp = true)
                .setContentTitle(context.getString(R.string.sharpening_stopped_title))
                .setContentText(context.getString(R.string.sharpening_stopped_text, game))
                .setAutoCancel(true)
                .build()
            manager.notify(TAG, appId, notification)
        }.onFailure { Log.w(TAG, "the notification could not be shown", it) }
    }

    private companion object {
        const val TAG = "GPSharpening"
        const val CHANNEL = "sharpening"
    }
}
