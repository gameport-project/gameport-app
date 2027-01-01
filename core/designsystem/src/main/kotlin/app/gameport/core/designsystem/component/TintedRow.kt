package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** A row that says its state by its colour: tinted by [colour], with a stripe of it at the left, its content set in from the stripe. */
fun Modifier.tintedRow(colour: Color, strength: Float = 0.12f): Modifier =
    clip(RoundedCornerShape(12.dp))
        .background(colour.copy(alpha = strength))
        .drawBehind { drawRect(colour, size = Size(4.dp.toPx(), size.height)) }
        .padding(start = 14.dp, end = 12.dp, top = 9.dp, bottom = 9.dp)
