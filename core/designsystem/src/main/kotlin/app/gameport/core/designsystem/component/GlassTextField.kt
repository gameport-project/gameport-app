package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.glassTextFieldColors

/** A field to type in, on glass, with what it is for above and why it is asked under it. */
@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    why: String,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    lines: IntRange = 1..1,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = { Text(why) },
        leadingIcon = leadingIcon,
        singleLine = lines.last == 1,
        minLines = lines.first,
        maxLines = lines.last,
        shape = RoundedCornerShape(20.dp),
        colors = glassTextFieldColors(),
        modifier = modifier.fillMaxWidth(),
    )
}
