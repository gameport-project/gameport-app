package app.gameport.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes

/** A button of the sign-in, with its icon and the outline a gamepad shows. */
@Composable
internal fun AuthButton(icon: ImageVector, text: Int, onClick: () -> Unit, modifier: Modifier = Modifier, kind: ButtonKind = ButtonKind.SECONDARY, enabled: Boolean = true) =
    PillButton(stringResource(text), icon, onClick, modifier.focusRing(Shapes.Pill), kind, enabled)

@Composable
internal fun CancelButton(onClick: () -> Unit) = AuthButton(Icons.Filled.Close, R.string.auth_cancel, onClick)

/** The narrow column of a step of the sign-in: its words, its field and its buttons. */
@Composable
internal fun AuthColumn(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)

/** A small line of explanation, centred. */
@Composable
internal fun AuthHint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
