package app.gameport.core.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass

/** One setting on its own card: a mark, its name and what it does, and its control at the far end. */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: ImageVector? = null,
    tint: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    control: @Composable () -> Unit = {},
) {
    SettingCard(title, modifier, text, icon, tint, onClick, control = control)
}

/** A setting that is on or off: the whole card is pressed. */
@Composable
fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, text: String? = null, icon: ImageVector? = null, enabled: Boolean = true, tint: Color = Color.Unspecified) {
    SettingRow(title, modifier, text, icon, tint, onClick = if (enabled) ({ onCheckedChange(!checked) }) else null) {
        GlassSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** One choice of a list in a window or a panel: the whole line is pressed. [role] says whether one or several can be chosen. */
@Composable
fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, role: Role = Role.RadioButton) {
    Row(
        modifier.fillMaxWidth().focusRing(Shapes.Pill).clip(Shapes.Pill).clickable(role = role, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Icon(Icons.Filled.Check, contentDescription = null, tint = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, modifier = Modifier.size(18.dp))
    }
}
