package app.gameport.core.install

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the process alive while something long runs (a game being installed, a port being downloaded): the service starts with the first
 * piece of work and stops after the last, whoever started each. Several kinds of work share it, so one finishing never stops the others.
 */
@Singleton
class ForegroundWork @Inject constructor(@ApplicationContext private val context: Context) {
    private val running = AtomicInteger()

    fun begin() {
        if (running.getAndIncrement() == 0) runCatching { ContextCompat.startForegroundService(context, intent()) }
    }

    fun end() {
        if (running.updateAndGet { (it - 1).coerceAtLeast(0) } == 0) context.stopService(intent())
    }

    private fun intent() = Intent(context, InstallForegroundService::class.java)
}
