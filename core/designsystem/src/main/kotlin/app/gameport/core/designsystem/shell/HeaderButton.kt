package app.gameport.core.designsystem.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import app.gameport.core.designsystem.theme.Shapes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.BadRed
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.controlGlass

/** The size of a round button of the header in this window. */
@Composable
fun headerButtonSize() = LocalConfiguration.current.screenWidthDp.let { width ->
    when {
        width < Dimens.CompactWidth.value -> Dimens.HeaderButtonCompact
        width < Dimens.HeaderWide.value -> Dimens.HeaderButtonNarrow
        else -> Dimens.HeaderButton
    }
}

/**
 * A round tool of the header: glass, filled with the accent when it is the page or the window on screen ([selected]), with a red [count] at its upper right when above zero.
 * [iconModifier] is for an icon that moves.
 */
@Composable
fun HeaderButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false, count: Int = 0, iconModifier: Modifier = Modifier, tint: Color = Color.White) {
    val size = headerButtonSize()
    Box(modifier.size(size)) {
        Box(
            Modifier
                .size(size)
                .focusRing(CircleShape)
                .then(if (selected) Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary) else Modifier.controlGlass(CircleShape))
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = if (selected) MaterialTheme.colorScheme.onPrimary else tint, modifier = iconModifier.size(18.dp))
        }
        if (count > 0) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
                color = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).offset(5.dp, (-5).dp).defaultMinSize(18.dp, 18.dp).background(BadRed, CircleShape).padding(horizontal = 4.dp).wrapContentSize(),
            )
        }
    }
}

/** A tool of the header with its name beside its icon, as tall as the round ones; on a phone, the round one alone. */
@Composable
fun HeaderPill(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (LocalConfiguration.current.screenWidthDp < Dimens.CompactWidth.value) {
        HeaderButton(icon, label, onClick, modifier)
        return
    }
    Row(
        modifier
            .height(headerButtonSize())
            .focusRing(Shapes.Pill)
            .controlGlass(Shapes.Pill)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}
