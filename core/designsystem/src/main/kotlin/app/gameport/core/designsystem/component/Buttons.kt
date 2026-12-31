package app.gameport.core.designsystem.component

import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.GlassBorderStrong
import app.gameport.core.designsystem.theme.InkOnLight
import app.gameport.core.designsystem.theme.LocalGlassTransparency
import app.gameport.core.designsystem.theme.glassBlur
import app.gameport.core.designsystem.theme.OnDangerRed
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.controlGlass
import app.gameport.core.designsystem.theme.glassControlFill

/**
 * What a button does: [PRIMARY] the one action of the page (filled with the accent), [SECONDARY] glass with an outline, [DESTRUCTIVE] solid red, it removes something,
 * [ATTENTION] solid orange, the way out of a problem, which must stand out from the buttons beside it.
 */
enum class ButtonKind { PRIMARY, SECONDARY, DESTRUCTIVE, ATTENTION }

/** A pill button with its icon. Buttons side by side have the same [height]. */
@Composable
fun PillButton(
    label: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.SECONDARY,
    enabled: Boolean = true,
    height: Dp = Dimens.Control,
    trailingIcon: ImageVector? = null,
) {
    val fill = when (kind) {
        ButtonKind.PRIMARY -> MaterialTheme.colorScheme.primary
        ButtonKind.SECONDARY -> glassControlFill(LocalGlassTransparency.current)
        ButtonKind.DESTRUCTIVE -> DangerRed
        ButtonKind.ATTENTION -> CompatOrange
    }
    val content = when (kind) {
        ButtonKind.PRIMARY -> MaterialTheme.colorScheme.onPrimary
        ButtonKind.SECONDARY -> Color.White
        ButtonKind.DESTRUCTIVE -> OnDangerRed
        ButtonKind.ATTENTION -> InkOnLight
    }
    // The room kept for a finger is around the button, never inside its glass, which would then be taller than the button.
    val room = Modifier.minimumInteractiveComponentSize()
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Button(
            onClick = onClick,
            modifier = room.then(modifier).focusRing(Shapes.Pill).heightIn(min = height).then(if (kind == ButtonKind.SECONDARY) Modifier.glassBlur(Shapes.Pill) else Modifier),
            enabled = enabled,
            shape = Shapes.Pill,
            colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = content),
            border = if (kind == ButtonKind.SECONDARY) BorderStroke(1.dp, GlassBorderStrong) else null,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            // A long label takes a second line rather than being cut.
            Text(label, textAlign = TextAlign.Center)
            if (trailingIcon != null) {
                Spacer(Modifier.width(8.dp))
                Icon(trailingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** An icon alone, round. [label] is what it says to who cannot see it. */
@Composable
fun CircleButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.SECONDARY,
    enabled: Boolean = true,
    size: Dp = Dimens.Control,
) {
    val surface = when (kind) {
        ButtonKind.PRIMARY -> Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary)
        ButtonKind.SECONDARY -> Modifier.controlGlass(CircleShape)
        ButtonKind.DESTRUCTIVE -> Modifier.clip(CircleShape).background(DangerRed)
        ButtonKind.ATTENTION -> Modifier.clip(CircleShape).background(CompatOrange)
    }
    val content = when (kind) {
        ButtonKind.PRIMARY -> MaterialTheme.colorScheme.onPrimary
        ButtonKind.SECONDARY -> Color.White
        ButtonKind.DESTRUCTIVE -> OnDangerRed
        ButtonKind.ATTENTION -> InkOnLight
    }
    WithTouchArea { touch ->
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = touch.then(modifier).size(size).focusRing(CircleShape).then(surface),
            colors = IconButtonDefaults.iconButtonColors(contentColor = content),
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(size / 2))
        }
    }
}
