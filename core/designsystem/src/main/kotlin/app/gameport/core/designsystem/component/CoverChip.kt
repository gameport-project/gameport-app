package app.gameport.core.designsystem.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** A label laid over a picture: small, with an opaque fill, so it reads on any cover. */
@Composable
fun CoverChip(label: String, modifier: Modifier = Modifier, accent: Color? = null, contentColor: Color = Color.White, leading: (@Composable () -> Unit)? = null) {
    GlassChip(label, modifier, contentColor = contentColor, accent = accent, leading = leading, textStyle = MaterialTheme.typography.labelSmall, verticalPadding = 2.dp, horizontalPadding = 9.dp, solid = true)
}
