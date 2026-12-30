package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.theme.GlassFill
import app.gameport.core.designsystem.theme.Shapes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** A pale block that holds the place of what is still being asked for. [modifier] gives its size. */
@Composable
fun SkeletonBlock(modifier: Modifier) {
    Box(modifier.background(GlassFill, Shapes.Cover))
}
