package app.gameport.feature.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.SwitchRow
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes

/** The words that open a section, and those of one that has nothing to list. */
@Composable
internal fun SectionText(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun PlainSwitch(title: Int, description: Int, checked: Boolean, onChanged: (Boolean) -> Unit) =
    SwitchRow(stringResource(title), checked, onChanged, Modifier.focusRing(Shapes.Card), text = stringResource(description))
