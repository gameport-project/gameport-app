package app.gameport.feature.ports

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.MessageBlock
import app.gameport.core.designsystem.component.MessageLine
import app.gameport.core.designsystem.component.MessageTone
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.portErrorText
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.ports.PortError
import app.gameport.core.ports.PortInstallState
import app.gameport.core.ports.Provided
import java.util.Locale

/** What the page has to say, in one block: what failed, what the port needs, what is to be done in it. */
@Composable
internal fun PortMessages(ui: PortUi, entry: PortEntry, actions: PortPageActions, players: PortPlayersUi, onPlayers: () -> Unit) {
    val state = ui.install
    val manifest = entry.manifest
    val language = Locale.getDefault().language
    // While an install runs or has failed, only what concerns it is said.
    val idle = state == null
    val lines = buildList {
        if (state is PortInstallState.Failed) add(MessageLine(MessageTone.BLOCKING, stringResource(errorTitle(state.error)), portErrorText(state)))
        if (entry.withdrawn) add(MessageLine(MessageTone.WARNING, stringResource(R.string.port_withdrawn_title), stringResource(R.string.port_withdrawn)))
        if (idle && !ui.canOpen && !entry.installable && !entry.withdrawn) {
            add(MessageLine(MessageTone.WARNING, stringResource(R.string.port_not_installable), stringResource(R.string.port_not_installable_reason)))
        }
        if (idle && ui.installed && !ui.canOpen) add(MessageLine(MessageTone.WARNING, stringResource(R.string.port_missing_title), stringResource(R.string.port_data_missing)))
        if (idle) provideText(ui, entry)?.let { add(MessageLine(MessageTone.WARNING, stringResource(R.string.port_provide_title), it)) }
        val destination = manifest.data?.destination
        if (idle && destination?.strategy == "adb-only") {
            add(MessageLine(MessageTone.WARNING, stringResource(R.string.port_computer_title), stringResource(R.string.port_computer_text, destination.path.orEmpty())))
        }
        if (idle) {
            val hints = manifest.post.map { it.hint.inLanguage(language) }.filter { it.isNotBlank() }
            hints.forEachIndexed { index, hint ->
                val open: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = if (index == 0 && ui.canOpen) ({
                    PillButton(stringResource(R.string.port_open), Icons.AutoMirrored.Filled.OpenInNew, actions.onPlay, height = Dimens.ControlSmall)
                }) else null
                add(MessageLine(MessageTone.INFO, stringResource(R.string.port_hints_title), hint, open))
            }
        }
        // The answer asked of who has the port installed: it stays on the page until given.
        if (idle && ui.installed && players.mine == null && !players.loading) {
            add(MessageLine(MessageTone.INFO, stringResource(R.string.port_votes_title), stringResource(R.string.port_votes_ask), {
                PillButton(stringResource(R.string.port_votes_answer), Icons.Filled.ThumbUp, onPlayers, height = Dimens.ControlSmall)
            }))
        }
    }
    MessageBlock(lines)
}

/** What only the player can bring, and is not known to be there: what it is, and where it goes. */
@Composable
private fun provideText(ui: PortUi, entry: PortEntry): String? {
    if (!ui.canOpen || ui.toProvide.isEmpty()) return null
    val language = Locale.getDefault().language
    val data = entry.manifest.data ?: return null
    val names = ui.toProvide.map { it.source.label.inLanguage(language).ifEmpty { it.source.id } }
    val choice = ui.toProvide.size > 1 && ui.toProvide.all { it.source.id in data.anyOf }
    val path = data.destination?.path.orEmpty()
    val first = if (choice) stringResource(R.string.port_provide_one_of, names.joinToString()) else stringResource(R.string.port_provide_text, names.joinToString())
    val where = when {
        data.destination?.strategy == "app-picker" -> stringResource(R.string.port_provide_picker)
        data.destination?.strategy == "adb-only" -> stringResource(R.string.port_provide_computer, path)
        path.isNotEmpty() -> stringResource(R.string.port_provide_folder, path)
        else -> stringResource(R.string.port_provide_unknown)
    }
    val unknown = if (path.isNotEmpty() && data.destination?.strategy != "adb-only" && ui.toProvide.any { it.state == Provided.UNKNOWN }) " " + stringResource(R.string.port_provide_unknown) else ""
    return "$first $where$unknown"
}

private fun errorTitle(error: PortError): Int = when (error) {
    PortError.WRONG_SIGNER -> R.string.port_error_title_author
    PortError.NEEDS_STORAGE_ACCESS -> R.string.port_error_title_folder
    PortError.NOT_SIGNED_IN -> R.string.port_error_title_account
    PortError.NOT_ENOUGH_SPACE -> R.string.port_error_title_space
    PortError.CORRUPT, PortError.WRONG_PACKAGE, PortError.UNREADABLE -> R.string.port_error_title_file
    PortError.OFFLINE, PortError.DOWNLOAD, PortError.NO_RELEASE, PortError.TOO_MANY_REQUESTS -> R.string.port_error_title_download
    else -> R.string.port_error_block_title
}
