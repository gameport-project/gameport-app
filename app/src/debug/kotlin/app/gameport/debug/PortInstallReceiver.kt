package app.gameport.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.gameport.core.catalog.PortCatalog
import app.gameport.core.catalog.forDevice
import app.gameport.core.device.DeviceProfile
import app.gameport.core.ports.PortInstaller
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * adb shell am broadcast -n app.gameport.dev/app.gameport.debug.PortInstallReceiver --es id <port id> [--es chosen <source ids, comma separated>] [--ez filesOnly true]
 * Test only. Installs a port of the catalog as the store does, and says each step of it (tag GPPortTest).
 */
@AndroidEntryPoint
class PortInstallReceiver : BroadcastReceiver() {
    @Inject lateinit var catalog: PortCatalog
    @Inject lateinit var device: DeviceProfile
    @Inject lateinit var installer: PortInstaller

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        CoroutineScope(Dispatchers.IO).launch {
            val load = catalog.load()
            Log.i(TAG, "catalog: ${load.ports.size} ports, ${load.skipped.size} left out ${load.skipped}")
            val entry = load.forDevice(device.vrPlatform?.id, device.countedModel).firstOrNull { it.manifest.id == id }
            if (entry == null) { Log.w(TAG, "no port $id for this device"); return@launch }
            Log.i(TAG, "${entry.manifest.name}: ${entry.compatibility}, installable=${entry.installable}, installed=${installer.isInstalled(entry.manifest)}")
            launch {
                var last = ""
                installer.states.collect { states ->
                    val text = states[id]?.toString().orEmpty().replace(Regex("progress=0\\.\\d{3,}"), "progress=…")
                    if (text != last) { last = text; Log.i(TAG, "state: ${text.ifEmpty { "done (not in progress)" }}") }
                }
            }
            val chosen = intent.getStringExtra("chosen").orEmpty().split(',').filter { it.isNotBlank() }.toSet()
            installer.install(entry.manifest, device.vrPlatform?.id, chosen, filesOnly = intent.getBooleanExtra("filesOnly", false))
        }
    }

    private companion object {
        const val TAG = "GPPortTest"
    }
}
