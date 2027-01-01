package app.gameport

import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.gameport.core.model.AppTrail
import app.gameport.core.settings.AppLocale
import app.gameport.core.sync.AppCrashLog
import app.gameport.core.sync.ReportStatus
import kotlinx.coroutines.runBlocking

/**
 * What opens when GamePort keeps ending before its home screen: the report can be sent or saved, and the app tried again. Only framework views and the crash log
 * itself, as anything else of the app may be what fails.
 */
class CrashRecoveryActivity : Activity() {
    private lateinit var status: TextView

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(runCatching { AppLocale.wrap(newBase) }.getOrDefault(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppCrashLog.claimRecovery()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(32), dp(32), dp(32), dp(32))
        }
        column.addView(text(getString(R.string.crash_loop_title), 24f))
        column.addView(text(getString(R.string.crash_loop_text), 16f))
        status = text("", 16f)
        column.addView(button(R.string.crash_send, R.drawable.ic_crash_send, primary = true, action = ::send))
        column.addView(button(R.string.crash_save, R.drawable.ic_crash_save) {
            val name = AppCrashLog.saveToDownloads()
            status.text = if (name == null) getString(R.string.crash_not_saved) else getString(R.string.crash_saved, name)
        })
        column.addView(button(R.string.crash_open, R.drawable.ic_crash_open) { open() })
        column.addView(button(R.string.crash_dismiss, R.drawable.ic_crash_close) { finishAndRemoveTask() })
        column.addView(status)
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.rgb(24, 26, 40), Color.rgb(10, 11, 18)))
            fitsSystemWindows = true
            addView(column, MATCH_PARENT, WRAP_CONTENT)
        })
    }

    // Left without opening the app: this process started nothing, so it is ended and the next opening is a whole, ordinary start.
    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && AppCrashLog.recovery) android.os.Process.killProcess(android.os.Process.myPid())
    }

    private fun send(source: View) {
        source.isEnabled = false
        status.setText(R.string.crash_sending)
        Thread {
            val result = runBlocking { AppCrashLog.send() }
            runOnUiThread {
                status.setText(when (result) {
                    ReportStatus.SENT -> R.string.crash_sent
                    ReportStatus.WAITING -> R.string.crash_waiting
                    else -> R.string.crash_failed
                })
                source.isEnabled = result != ReportStatus.SENT
            }
        }.start()
    }

    private fun open() {
        AppCrashLog.recovery = false
        // Should this fail again, the count of failed starts brings this screen back.
        runCatching { (application as GamePortApplication).startServices() }.onFailure {
            Log.e("GPCrash", "GamePort's services did not start", it)
            AppTrail.note("services did not start: ${it.javaClass.simpleName}")
        }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(16))
    }

    /** The pills of the app, drawn without it: white for what is asked for first, glass for the others. */
    private fun button(label: Int, icon: Int, primary: Boolean = false, action: (View) -> Unit) = Button(this).apply {
        val ink = if (primary) Color.rgb(27, 31, 36) else Color.WHITE
        setText(label)
        isAllCaps = false
        setTextColor(ink)
        stateListAnimator = null
        gravity = Gravity.CENTER
        setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
        compoundDrawableTintList = ColorStateList.valueOf(ink)
        compoundDrawablePadding = dp(8)
        val pill = GradientDrawable().apply {
            cornerRadius = dp(26).toFloat()
            setColor(if (primary) Color.WHITE else Color.argb(31, 255, 255, 255))
            if (!primary) setStroke(dp(1), Color.argb(64, 255, 255, 255))
        }
        background = RippleDrawable(ColorStateList.valueOf(Color.argb(60, 128, 128, 128)), pill, null)
        setPadding(dp(24), dp(8), dp(24), dp(8))
        layoutParams = LinearLayout.LayoutParams(dp(320), dp(52)).apply { bottomMargin = dp(12) }
        setOnClickListener(action)
    }
}
