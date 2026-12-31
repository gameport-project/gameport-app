package app.gameport.core.designsystem.component

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
    /** A mark on a tile above the title; the two answers then share the width of the window. */
    icon: ImageVector? = null,
) {
    if (icon != null) {
        BackdropDialog(
            onDismissRequest = onDismiss,
            title = { TiledDialogTitle(icon, title) },
            text = { Text(text) },
            pinned = {
                SharedDialogButtons(
                    listOf<@Composable (Modifier) -> Unit>(
                        { PillButton(dismissLabel, dismissIcon, onDismiss, it) },
                        { PillButton(confirmLabel, confirmIcon, onConfirm, it, kind = if (danger) ButtonKind.DESTRUCTIVE else ButtonKind.PRIMARY) },
                    ),
                )
            },
        )
        return
    }
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { PillButton(confirmLabel, confirmIcon, onConfirm, kind = if (danger) ButtonKind.DESTRUCTIVE else ButtonKind.PRIMARY) },
        dismissButton = { PillButton(dismissLabel, dismissIcon, onDismiss) },
    )
}
