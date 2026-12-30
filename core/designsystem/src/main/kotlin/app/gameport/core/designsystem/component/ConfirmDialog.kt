package app.gameport.core.designsystem.component

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/** A question with two answers, on the window of the app. [danger] makes the confirming button the solid red of what removes something. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    confirmIcon: ImageVector,
    dismissLabel: String,
    dismissIcon: ImageVector,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
) {
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { PillButton(confirmLabel, confirmIcon, onConfirm, kind = if (danger) ButtonKind.DESTRUCTIVE else ButtonKind.PRIMARY) },
        dismissButton = { PillButton(dismissLabel, dismissIcon, onDismiss) },
    )
}
