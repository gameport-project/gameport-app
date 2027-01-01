package app.gameport.core.designsystem.component

import android.icu.text.DisplayContext
import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import android.icu.util.ULocale

/** "2 hours ago", in [locale]; [short] writes it as "2 hr. ago", for where there is little room. */
fun timeAgo(then: Long, now: Long, locale: ULocale, short: Boolean = false): String {
    val minutes = ((now - then) / 60_000L).coerceAtLeast(0)
    val (amount, unit) = when {
        minutes < 60 -> minutes to RelativeUnit.MINUTES
        minutes < 24 * 60 -> minutes / 60 to RelativeUnit.HOURS
        else -> minutes / (24 * 60) to RelativeUnit.DAYS
    }
    val style = if (short) RelativeDateTimeFormatter.Style.SHORT else RelativeDateTimeFormatter.Style.LONG
    val formatter = RelativeDateTimeFormatter.getInstance(locale, null, style, DisplayContext.CAPITALIZATION_NONE)
    return formatter.format(amount.toDouble(), Direction.LAST, unit)
}
