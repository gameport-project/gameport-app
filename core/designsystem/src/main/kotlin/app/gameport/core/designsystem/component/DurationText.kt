package app.gameport.core.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.R

/** A time spent playing, in words: "4 h 12", "25 min", "less than a minute". */
@Composable
fun durationText(minutes: Int): String = when {
    minutes <= 0 -> stringResource(R.string.duration_none)
    minutes < 60 -> stringResource(R.string.duration_minutes, minutes)
    else -> stringResource(R.string.duration_hours, minutes / 60, minutes % 60)
}
