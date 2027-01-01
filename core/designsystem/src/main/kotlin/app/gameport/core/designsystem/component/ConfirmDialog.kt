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
    /** The mark on the tile above the title; the one of the confirming button when not given. */
    icon: ImageVector? = null,
) {
    WindowDialog(
        onDismissRequest = onDismiss,
        icon = icon ?: confirmIcon,
        title = title,
        text = text,
        buttons = listOf(
            { PillButton(dismissLabel, dismissIcon, onDismiss, it, height = WindowButtonHeight) },
            { PillButton(confirmLabel, confirmIcon, onConfirm, it, kind = if (danger) ButtonKind.DESTRUCTIVE else ButtonKind.PRIMARY, height = WindowButtonHeight) },
        ),
    )
}
