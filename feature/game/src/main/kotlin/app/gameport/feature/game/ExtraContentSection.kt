package app.gameport.feature.game

import android.text.format.Formatter
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.NoticeBlock
import app.gameport.core.designsystem.component.NoticeLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.model.ExtraContent
import app.gameport.core.model.ExtraContentItem

/**
 * The extra content (DLC) of an installed game that the account has, in the game's settings: each with its size, whether it is on the device, and what can be done with
 * it (install, take off). One thing is done at a time: while it runs, its row shows the progress and every button waits.
 */
@Composable
internal fun ExtraContentSection(
    extra: ExtraContent,
    onInstall: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onDismissError: () -> Unit,
) {
    val context = LocalContext.current
    val work = extra.work
    val busy = work != null && work.error == null
    Text(stringResource(R.string.extra_legend), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    extra.items.forEach { item -> ExtraContentRow(item, extra, busy, context, onInstall, onRemove) }
    work?.error?.let { error ->
        NoticeBlock(
            listOf(
                NoticeLine(stringResource(R.string.extra_failed, error), dot = DangerRed, actions = lineActions(ownLine = true) {
                    PillButton(stringResource(R.string.issue_dismiss), Icons.Filled.Close, onDismissError)
                }),
            ),
        )
    }
}

@Composable
private fun ExtraContentRow(
    item: ExtraContentItem,
    extra: ExtraContent,
    busy: Boolean,
    context: android.content.Context,
    onInstall: (Int) -> Unit,
    onRemove: (Int) -> Unit,
) {
    val working = extra.work?.takeIf { it.dlcAppId == item.appId && it.error == null }
    SettingCard(
        item.name,
        text = when {
            working?.removing == true -> stringResource(R.string.extra_removing)
            working != null -> stringResource(R.string.extra_downloading, (working.progress * 100).toInt())
            item.installed -> stringResource(R.string.extra_installed)
            else -> stringResource(R.string.extra_not_installed, Formatter.formatFileSize(context, item.downloadBytes))
        },
        controlWidth = 160.dp,
        control = {
            when {
                item.installed && item.removable -> PillButton(stringResource(R.string.extra_remove), Icons.Filled.Delete, { onRemove(item.appId) }, kind = ButtonKind.DESTRUCTIVE, enabled = !busy)
                item.installed -> Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.extra_installed), modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                else -> PillButton(stringResource(R.string.extra_install), Icons.Filled.Add, { onInstall(item.appId) }, enabled = !busy)
            }
        },
    ) {
        if (working != null && !working.removing) LinearProgressIndicator(progress = { working.progress }, modifier = Modifier.fillMaxWidth())
        if (item.installed && !item.removable) {
            Text(stringResource(R.string.extra_with_game), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
