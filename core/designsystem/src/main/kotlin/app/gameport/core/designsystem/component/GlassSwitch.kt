package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** The switch of the app: the accent with a dark knob when on, a dark track with a grey knob of the same size when off. */
@Composable
fun GlassSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        // With something on the knob, even nothing to see, it keeps its full size when off.
        thumbContent = { Spacer(Modifier) },
        colors = SwitchDefaults.colors(uncheckedTrackColor = Color.Black.copy(alpha = 0.45f), uncheckedThumbColor = OFF_KNOB, uncheckedBorderColor = Color.Transparent),
    )
}

private val OFF_KNOB = Color(0xFF8E96B4)
