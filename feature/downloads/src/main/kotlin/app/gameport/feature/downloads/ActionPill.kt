package app.gameport.feature.downloads

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes

/** An action of a line of the downloads, with its icon and the outline a gamepad shows. */
@Composable
internal fun ActionPill(label: Int, icon: ImageVector, onClick: () -> Unit, kind: ButtonKind = ButtonKind.SECONDARY) =
    PillButton(stringResource(label), icon, onClick, Modifier.focusRing(Shapes.Pill), kind)
