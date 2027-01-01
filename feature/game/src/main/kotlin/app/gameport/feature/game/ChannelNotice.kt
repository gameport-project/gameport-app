package app.gameport.feature.game

import app.gameport.core.designsystem.component.TiledDialogTitle
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.BackdropMenuItem
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.MenuButton
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.model.UpdateChannel
import java.util.Date

/**
 * Asked when a game with nothing on the normal channel is installed: there is no Android version on it, there is one on these channels, and the player picks which to install. The most
 * recently updated one is picked at first.
 */
@Composable
internal fun ChannelChoiceDialog(channels: List<UpdateChannel>, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val context = LocalContext.current
    var picked by rememberSaveable { mutableStateOf(channels.maxByOrNull { it.updatedSeconds }?.name) }
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = { TiledDialogTitle(Icons.Filled.Download, stringResource(R.string.game_channel_dialog_title)) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.game_channel_dialog_text))
                MenuButton(stringResource(R.string.game_channel_dialog_pick, picked.orEmpty()), null) { close ->
                    channels.forEach { channel ->
                        val date = if (channel.updatedSeconds > 0) DateFormat.getMediumDateFormat(context).format(Date(channel.updatedSeconds * 1000)) else null
                        BackdropMenuItem(channel.name, { picked = channel.name; close() }, selected = channel.name == picked, text = date)
                    }
                }
            }
        },
        confirmButton = { PillButton(stringResource(R.string.game_install), Icons.Filled.Download, { picked?.let(onConfirm) }, kind = ButtonKind.PRIMARY, enabled = picked != null) },
        dismissButton = { PillButton(stringResource(R.string.game_settings_cancel), Icons.Filled.Close, onDismiss) },
    )
}
