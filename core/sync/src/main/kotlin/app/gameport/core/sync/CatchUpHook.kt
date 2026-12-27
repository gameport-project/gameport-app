package app.gameport.core.sync

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log

/** Asks the hook of a patched game to send its saves. */
internal fun interface CatchUpHook {
    /** [done]: the hook says it is done. [open]: its process is more than one started for this. */
    class Answer(val done: Boolean, val open: Boolean)

    /** [look]: a whole look at Steam Cloud, even when nothing changed since the last send. Null when the game does not answer. */
    fun catchUp(packageName: String, look: Boolean): Answer?
}

/** Through the provider of the game's hook, which starts the game's process. A game patched before this existed refuses, and is left to its next start. */
internal class ProviderCatchUpHook(private val context: Context) : CatchUpHook {
    override fun catchUp(packageName: String, look: Boolean): CatchUpHook.Answer? = try {
        val answer = context.contentResolver.call(Uri.parse("content://$packageName.gameporthook"), "catchup", null, Bundle().apply { putBoolean("look", look) })
        val status = answer?.getString("status")
        Log.i(TAG, "$packageName: asked to send its saves -> $status")
        answer?.let { CatchUpHook.Answer(done = status == "OK", open = it.getBoolean("open")) }
    } catch (e: Exception) {
        Log.i(TAG, "$packageName: could not send the saves now, they wait for its next start: $e")
        null
    }

    private companion object {
        const val TAG = "GPCatchUp"
    }
}
