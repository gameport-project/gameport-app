package app.gameport.core.install

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Keeps the process alive while something long runs (a game being installed, a port being downloaded): the service starts with the first
 * piece of work and stops after the last, whoever started each. Several kinds of work share it, so one finishing never stops the others.
 */
@Singleton
class ForegroundWork @Inject constructor(@ApplicationContext private val context: Context, private val gate: UpdateGate) {
    private var running = 0
    private val _busy = MutableStateFlow(false)

    /** True while any of it runs, a port as well as a game: the screen stays on, and GamePort does not update itself (see [UpdateGate]). */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    val isRunning: Boolean get() = _busy.value

    // The service is asked to start and to stop with the count held, so that the two reach the system in the order of the work.
    @Synchronized
    fun begin() {
        if (running++ > 0) return
        tell(true)
        runCatching { ContextCompat.startForegroundService(context, intent()) }
    }

    @Synchronized
    fun end() {
        if (running == 0 || --running > 0) return
        tell(false)
        // Not stopService: a job that ends at once (a download that fails to start) would stop the service before it announced itself as a foreground service, and
        // Android ends the whole app for that. The service is asked to stop, and does it after announcing itself.
        runCatching { ContextCompat.startForegroundService(context, intent().setAction(InstallForegroundService.ACTION_STOP)) }
            .onFailure { runCatching { context.stopService(intent()) } }
    }

    private fun tell(busy: Boolean) {
        _busy.value = busy
        gate.setGamesBusy(busy)
    }

    private fun intent() = Intent(context, InstallForegroundService::class.java)
}
