package app.gameport.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.gameport.feature.ports.PortsNewsPreview
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * adb shell am broadcast -n app.gameport.dev/app.gameport.debug.PortsNewsPreviewReceiver
 * Shows the window that tells of the ports wherever the app is, an account or not. Closing it is not remembered. Add `--ez show false` to close it.
 */
@AndroidEntryPoint
class PortsNewsPreviewReceiver : BroadcastReceiver() {
    @Inject lateinit var preview: PortsNewsPreview

    override fun onReceive(context: Context, intent: Intent) = preview.show(intent.getBooleanExtra("show", true))
}
