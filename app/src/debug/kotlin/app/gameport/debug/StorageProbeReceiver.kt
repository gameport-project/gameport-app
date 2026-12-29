package app.gameport.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * adb shell am broadcast -n app.gameport.dev/app.gameport.debug.StorageProbeReceiver --es own <package installed by GamePort> --es other <package it did not install>
 * Test only. Says where GamePort can write on this device (tag GPProbe): shared storage, Download, and the data and expansion folders of
 * a game it installed and of one it did not. It cleans up after itself.
 *
 * With `--es leave <folder>,<folder>` it instead creates those folders (each with a small file) under Download/GamePortProbe and leaves them,
 * to check that another app can read what GamePort wrote there. With `--ez clean true` it removes Download/GamePortProbe.
 */
class StorageProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val root0 = Environment.getExternalStorageDirectory()
        if (intent.getBooleanExtra("clean", false)) {
            Log.i(TAG, "removed: ${File(root0, "Download/GamePortProbe").deleteRecursively()}")
            return
        }
        intent.getStringExtra("leave")?.let { names ->
            for (name in names.split(',').filter { it.isNotBlank() }) {
                val dir = File(root0, "Download/GamePortProbe/$name")
                Log.i(TAG, "left $name: ${runCatching { dir.mkdirs(); File(dir, "probe.txt").writeText("probe"); "ok" }.getOrElse { "refused: ${it.message}" }}")
            }
            return
        }
        val own = intent.getStringExtra("own")
        val other = intent.getStringExtra("other")
        val root = Environment.getExternalStorageDirectory()
        Log.i(TAG, "all files access (MANAGE_EXTERNAL_STORAGE): ${Environment.isExternalStorageManager()}")
        val targets = buildList {
            add("shared root folder" to File(root, "GamePortProbe"))
            add("Download" to File(root, "Download/GamePortProbe"))
            add("Documents" to File(root, "Documents/GamePortProbe"))
            own?.let {
                add("obb of a game GamePort installed" to File(root, "Android/obb/$it/GamePortProbe"))
                add("data of a game GamePort installed" to File(root, "Android/data/$it/files/GamePortProbe"))
            }
            other?.let {
                add("obb of a game GamePort did not install" to File(root, "Android/obb/$it/GamePortProbe"))
                add("data of a game GamePort did not install" to File(root, "Android/data/$it/files/GamePortProbe"))
            }
        }
        for ((label, dir) in targets) Log.i(TAG, "$label: ${tryWrite(dir)}")
    }

    private fun tryWrite(dir: File): String = try {
        val made = dir.exists() || dir.mkdirs()
        val file = File(dir, "probe.txt")
        file.writeText("probe")
        val back = file.readText() == "probe"
        file.delete()
        dir.delete()
        "write ok (folder made: $made, read back: $back)"
    } catch (e: IOException) {
        "refused: ${e.message}"
    } catch (e: SecurityException) {
        "refused: ${e.message}"
    }

    private companion object {
        const val TAG = "GPProbe"
    }
}
