package app.gameport.feature.settings

import android.text.format.DateUtils
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.component.NoteImage
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.install.UpdateGate
import app.gameport.core.model.AppUpdateFailure
import app.gameport.core.model.AppUpdateState
import app.gameport.core.model.NoteBlock
import app.gameport.core.model.ReleaseNotes

/** The installed version, the state of the search for a newer one, and the switch for the automatic search. */
@Composable
internal fun UpdatesSection(
    installedVersion: String,
    state: AppUpdateState,
    blocker: UpdateGate.Blocker?,
    canUpdateInPlace: Boolean,
    checkHours: Int,
    onCheckHoursChanged: (Int) -> Unit,
    hasPorts: Boolean,
    portCheckHours: Int,
    onPortCheckHoursChanged: (Int) -> Unit,
    onCheck: () -> Unit,
    onUpdate: () -> Unit,
    onNotesFocused: () -> Unit,
) {
    val french = LocalConfiguration.current.locales[0].language == "fr"
    val busy = state is AppUpdateState.Checking || state is AppUpdateState.Downloading || state is AppUpdateState.Installing
    val statusColor = MaterialTheme.colorScheme.error
    val status = when (state) {
        AppUpdateState.Idle -> stringResource(R.string.settings_updates_never)
        AppUpdateState.Checking -> stringResource(R.string.settings_updates_checking)
        is AppUpdateState.UpToDate -> stringResource(R.string.settings_updates_up_to_date, ago(state.checkedAtMillis))
        is AppUpdateState.Available -> stringResource(R.string.settings_updates_available, state.release.version)
        is AppUpdateState.Downloading -> stringResource(R.string.settings_updates_downloading, state.release.version, (state.progress * 100).toInt())
        is AppUpdateState.Installing -> stringResource(R.string.settings_updates_installing, state.release.version)
        is AppUpdateState.Failed -> stringResource(
            when (state.reason) {
                AppUpdateFailure.OFFLINE -> R.string.settings_updates_failed_offline
                AppUpdateFailure.DOWNLOAD -> R.string.settings_updates_failed_download
                AppUpdateFailure.NOT_ENOUGH_SPACE -> R.string.settings_updates_failed_space
                AppUpdateFailure.DIFFERENT_SIGNATURE -> R.string.settings_updates_failed_signature
                AppUpdateFailure.REFUSED -> R.string.settings_updates_failed_refused
                AppUpdateFailure.OTHER -> R.string.settings_updates_failed_other
            },
        )
    }
    val upToDate = state is AppUpdateState.UpToDate
    SettingCard(
        stringResource(R.string.settings_updates_installed, installedVersion), text = status.takeIf { state !is AppUpdateState.Failed }, icon = if (upToDate) Icons.Outlined.Check else Icons.Outlined.Sync,
        control = if (upToDate) ({ Text(stringResource(R.string.settings_updates_badge), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = OkGreen) }) else null,
    ) {
        if (state is AppUpdateState.Failed) Text(status, style = MaterialTheme.typography.bodySmall, color = statusColor)
        if (state is AppUpdateState.Downloading) {
            LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
        }
    }

    val release = when (state) {
        is AppUpdateState.Available -> state.release
        is AppUpdateState.Downloading -> state.release
        is AppUpdateState.Installing -> state.release
        is AppUpdateState.Failed -> state.release
        else -> null
    }
    release?.notes?.let { ReleaseNotes.whatsNewBlocks(it, french, "https://raw.githubusercontent.com/gameport-project/gameport-app/${release.tag}") }?.takeIf { it.isNotEmpty() }?.let { blocks ->
        WhatsNew(blocks, onNotesFocused)
    }

    val offered = state is AppUpdateState.Available || (state is AppUpdateState.Failed && state.release != null)
    if (offered && !canUpdateInPlace) {
        Text(stringResource(R.string.settings_updates_dev_build), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    blocker?.let {
        Text(
            stringResource(if (it == UpdateGate.Blocker.GAMES_BUSY) R.string.settings_updates_blocked_games else R.string.settings_updates_blocked_sync),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    SettingCard(stringResource(R.string.settings_updates_check), icon = Icons.Outlined.Sync, controlWidth = if (offered) 340.dp else 200.dp, control = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val install = offered && canUpdateInPlace
            if (install) {
                val version = release?.version.orEmpty()
                PillButton(
                    stringResource(R.string.settings_updates_update, version), Icons.Filled.Download, onUpdate,
                    Modifier, ButtonKind.PRIMARY, enabled = !busy && blocker == null,
                )
            }
            PillButton(stringResource(R.string.settings_updates_check), Icons.Filled.Refresh, onCheck, Modifier, if (install) ButtonKind.SECONDARY else ButtonKind.PRIMARY, enabled = !busy)
        }
    })

    SegmentedSetting(
        R.string.settings_updates_auto, Icons.Outlined.Schedule, CHECK_HOURS, checkHours, { intervalLabel(it) }, onCheckHoursChanged,
        text = stringResource(R.string.settings_updates_auto_description),
    )
    if (hasPorts) SegmentedSetting(
        R.string.settings_updates_ports, Icons.Outlined.Power, PORT_CHECK_HOURS, portCheckHours, { intervalLabel(it) }, onPortCheckHoursChanged,
        text = stringResource(R.string.settings_updates_ports_description),
    )
}

/** The choices for the look at the installed ports; 12 hours is the default. */
private val PORT_CHECK_HOURS = listOf(6, 12, 24, 48, 0)

/** The choices for how often the app opens with a look for a new version; 0 is never. */
private val CHECK_HOURS = listOf(2, 4, 6, 8, 12, 0)

@Composable
private fun intervalLabel(hours: Int): String =
    if (hours <= 0) stringResource(R.string.settings_updates_never_check) else stringResource(R.string.settings_hours_short, hours)

@Composable
private fun ago(millis: Long): String =
    DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

/** The notes of the offered version in a tinted box of fixed height that fades out at its foot, opened in full by a tap or a press. A focus on it brings the top of the page back, since nothing above it can take the focus. */
@Composable
private fun WhatsNew(blocks: List<NoteBlock>, onFocused: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shape = Shapes.Card
    Column(
        Modifier
            .fillMaxWidth()
            .focusRing(shape)
            .glass(shape)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .clickable { open = !open }
            .padding(16.dp)
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_updates_whats_new), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
        Column(
            Modifier
                .then(if (open) Modifier else Modifier.heightIn(max = COLLAPSED_NOTES_HEIGHT).clipToBounds().fadeOutAtBottom())
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            blocks.forEach { block ->
                when (block) {
                    is NoteBlock.Line -> Text(block.text, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    is NoteBlock.Image -> NoteImage(block.url, block.description)
                }
            }
        }
    }
}

private val COLLAPSED_NOTES_HEIGHT = 120.dp

private fun Modifier.fadeOutAtBottom(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(
        brush = Brush.verticalGradient(0.55f to Color.Black, 1f to Color.Transparent),
        blendMode = BlendMode.DstIn,
    )
}
