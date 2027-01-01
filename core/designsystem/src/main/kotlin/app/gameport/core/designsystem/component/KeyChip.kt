package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** A button of a controller written as a key: a small raised cap, or a dashed one, muted, where [empty] says that nothing is there. */
@Composable
fun KeyChip(label: String, modifier: Modifier = Modifier, empty: Boolean = false) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = if (empty) 0.04f else 0.08f))
            .drawBehind {
                val radius = CornerRadius(8.dp.toPx())
                val line = 1.dp.toPx()
                drawRoundRect(
                    Color.White.copy(alpha = 0.22f),
                    Offset(line / 2, line / 2),
                    Size(size.width - line, size.height - line),
                    radius,
                    Stroke(line, pathEffect = if (empty) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null),
                )
                // The edge of the cap, thicker at the bottom.
                if (!empty) drawRect(Color.White.copy(alpha = 0.18f), Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 3.dp.toPx()))
            }
            .heightIn(min = 30.dp)
            .padding(horizontal = 11.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White.copy(alpha = if (empty) 0.65f else 1f))
    }
}
