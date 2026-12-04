package app.gameport.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.gameport.core.sync.AchievementNotifier
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * adb shell am broadcast -n app.gameport.dev/app.gameport.debug.NotificationDebugReceiver --es package <installed game package> --es names NAME1,NAME2
 * Announces those achievements with the notification the game's hook would have asked for, to see what a device does with it. Nothing is sent to Steam.
 */
@AndroidEntryPoint
class NotificationDebugReceiver : BroadcastReceiver() {
    @Inject lateinit var notifier: AchievementNotifier

    override fun onReceive(context: Context, intent: Intent) {
        val packageName = intent.getStringExtra("package").orEmpty()
        val names = intent.getStringExtra("names").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        Log.i("GPNotify", "announcing $names for $packageName")
        notifier.unlocked(packageName, names)
    }
}
