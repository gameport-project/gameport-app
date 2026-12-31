package app.gameport.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.widthIn
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes

/** The one main action of a detail page, as wide as its column. Its words go to a second line rather than being cut. */
@Composable
fun MainActionButton(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, secondary: Boolean = false) {
    Button(
        onClick = onClick,
        modifier = modifier
            .then(if (windowSize().compact) Modifier.fillMaxWidth() else Modifier.widthIn(max = Dimens.MainActionWidth).fillMaxWidth())
            .focusRing(Shapes.Pill)
            .heightIn(min = Dimens.MainActionHeight),
        enabled = enabled,
        shape = Shapes.Pill,
        // Glass when the action goes against the advice of the page.
        colors = if (secondary) ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.10f), contentColor = Color.White) else ButtonDefaults.buttonColors(),
        border = if (secondary) BorderStroke(1.dp, Color.White.copy(alpha = 0.30f)) else null,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
    }
}
