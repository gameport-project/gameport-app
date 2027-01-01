package app.gameport.feature.ports

import app.gameport.core.designsystem.component.TiledDialogTitle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.PillButton
import java.util.Locale

/** With several games missing: which one the folder to choose holds, with what a personal copy does. */
@Composable
internal fun OwnCopyDialog(ui: PortUi, games: List<DataSource>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val language = Locale.getDefault().language
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = { TiledDialogTitle(Icons.Filled.Folder, stringResource(R.string.port_manual_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.port_manual_text, ui.dropFolder), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                games.forEach { source ->
                    PillButton(source.label.inLanguage(language).ifEmpty { source.id }, Icons.Outlined.FolderOpen, { onPick(source.id) }, Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { PillButton(stringResource(R.string.port_cancel), Icons.Filled.Close, onDismiss) },
    )
}
