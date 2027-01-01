package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.model.PillSize

/** What the button of a [CoverPanel] does. */
data class CoverAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/** What rises over the foot of a highlighted cover: its name, what is known of it in [detail], and its one action. */
@Composable
fun CoverPanel(title: String, action: CoverAction, size: PillSize, detail: @Composable () -> Unit = {}) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.3f to Color.Black.copy(alpha = 0.82f), 1f to Color.Black.copy(alpha = 0.94f)))
            .padding(start = 8.dp, end = 8.dp, top = 30.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            title, style = MaterialTheme.typography.labelLarge.copy(fontSize = size.textSp.sp), color = Color.White,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        detail()
        PillButton(action.label, action.icon, action.onClick, Modifier.fillMaxWidth(), kind = ButtonKind.PRIMARY, height = (size.iconDp + 16).dp)
    }
}
