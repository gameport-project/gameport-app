package app.gameport.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.GlassSlider
import app.gameport.core.designsystem.component.SegmentedPills
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.component.SwitchRow

/** The words that open a section, and those of one that has nothing to list. */
@Composable
internal fun SectionText(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A small title over a group of related settings. */
@Composable
internal fun GroupLabel(title: Int) = Text(
    stringResource(title),
    Modifier.padding(top = 8.dp),
    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
internal fun PlainSwitch(title: Int, description: Int, checked: Boolean, icon: ImageVector, onChanged: (Boolean) -> Unit) =
    SwitchRow(stringResource(title), checked, onChanged, Modifier, text = stringResource(description), icon = icon)

/** A setting with a few exclusive values, in one pill at the end of its card. [onReset] is given only while the value is not the default one. */
@Composable
internal fun <T> SegmentedSetting(
    title: Int,
    icon: ImageVector,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    text: String? = null,
    tint: Color = Color.Unspecified,
    onReset: (() -> Unit)? = null,
) {
    // Roughly what the pill takes, to know whether it fits beside the words.
    val width = options.map { (label(it).length * 7 + 24).coerceAtLeast(38) }.sum().dp
    SettingCard(stringResource(title), text = text, icon = icon, tint = tint, controlWidth = width.coerceAtMost(PILLS_WIDEST), control = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            onReset?.let { ResetDot(it) }
            SegmentedPills(options, selected, label, onSelect)
        }
    })
}

/** A value from 0 to 100 set with a slider at the end of its card, the value written after it. */
@Composable
internal fun SliderSetting(title: Int, icon: ImageVector, value: Int, text: String?, shown: String, onChange: (Int) -> Unit, onReset: (() -> Unit)? = null) {
    SettingCard(stringResource(title), text = text, icon = icon, controlWidth = SLIDER_WIDTH, control = {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            onReset?.let { ResetDot(it) }
            GlassSlider(value, onChange, Modifier.width(228.dp))
            Text(shown, Modifier.widthIn(min = 46.dp), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        }
    })
}

/** Puts one setting back to its default. */
@Composable
internal fun ResetDot(onClick: () -> Unit) = CircleButton(Icons.Outlined.Refresh, stringResource(R.string.settings_reset_option), onClick, size = 34.dp)

private val PILLS_WIDEST = 520.dp
private val SLIDER_WIDTH = 300.dp
