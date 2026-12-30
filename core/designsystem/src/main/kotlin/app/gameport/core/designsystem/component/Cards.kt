package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** A block of a page on the one glass. */
@Composable
fun GlassCard(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.glass(Shapes.Card).padding(padding), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** The title of a row or of a block of a page, with its mark at the left and, when given, something at the far end. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color = Color.Unspecified, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, contentDescription = null, tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else color, modifier = Modifier.size(18.dp))
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = color)
        trailing?.invoke()
    }
}
