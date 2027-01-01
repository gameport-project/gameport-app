package app.gameport.feature.ports

import app.gameport.core.designsystem.component.TiledDialogTitle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.model.PortReportLine
import app.gameport.core.model.PortReports
import app.gameport.core.model.PortVote
import app.gameport.core.model.Verdict
import app.gameport.core.settings.PortVerdicts
import app.gameport.core.sync.PortVotes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the page of a port knows of the votes: what players said (null while not read), and the answer given on this device. */
data class PortPlayersUi(val loading: Boolean = true, val reports: PortReports? = null, val mine: PortVote? = null, val share: Boolean = true)

@HiltViewModel
class PortPlayersViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val verdicts: PortVerdicts,
    private val votes: PortVotes,
) : ViewModel() {
    private val id = savedStateHandle.toRoute<PortRoute>().id
    private val read = MutableStateFlow<Pair<Boolean, PortReports?>>(true to null)

    init {
        refresh()
    }

    val ui: StateFlow<PortPlayersUi> = combine(read, verdicts.book, verdicts.share) { (loading, reports), book, share ->
        PortPlayersUi(loading, reports, book.votes[id], share)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PortPlayersUi())

    /** Reads what players said; what was read before stays when the relay does not answer. */
    fun refresh() {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val reports = votes.reports(id)
        read.value = false to (reports ?: read.value.second)
    }

    fun vote(works: Boolean, version: String?) {
        verdicts.answer(id, works, version)
        viewModelScope.launch {
            votes.flush()
            load()
        }
    }
}

/** What players say of the port, there before it is downloaded, and the answer of this player once it is installed: the window opened from the label of the devices. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PortPlayersDialog(installed: Boolean, version: String?, onClose: () -> Unit, viewModel: PortPlayersViewModel) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    BackdropDialog(
        onDismissRequest = onClose,
        title = { TiledDialogTitle(Icons.Filled.Groups, stringResource(R.string.port_votes_title)) },
        confirmButton = { PillButton(stringResource(R.string.port_menu_close), Icons.Filled.Close, onClose) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val reports = ui.reports
                when {
                    reports == null -> Quiet(stringResource(if (ui.loading) R.string.port_votes_loading else R.string.port_votes_unreadable))
                    reports.reports.isEmpty() -> Quiet(stringResource(R.string.port_votes_none))
                    else -> {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlassChip(stringResource(R.string.port_votes_works_count, reports.works), contentColor = PortColors.Verified, accent = PortColors.Verified)
                            GlassChip(stringResource(R.string.port_votes_fails_count, reports.fails), contentColor = PortColors.Warning, accent = PortColors.Warning)
                        }
                        reports.reports.take(SHOWN_LINES).forEach { ReportLine(it) }
                    }
                }
                if (!installed) {
                    Quiet(stringResource(R.string.port_votes_need_install))
                    return@Column
                }
                Text(stringResource(R.string.port_votes_ask), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoteButton(works = true) { viewModel.vote(true, version) }
                    VoteButton(works = false) { viewModel.vote(false, version) }
                }
                ui.mine?.let { mine ->
                    Text(stringResource(R.string.port_votes_mine, stringResource(if (mine.works) R.string.port_votes_works else R.string.port_votes_fails)), style = MaterialTheme.typography.bodyMedium)
                    if (!mine.sent && ui.share) Quiet(stringResource(R.string.port_votes_waiting))
                }
                Quiet(stringResource(if (ui.share) R.string.port_votes_carries else R.string.port_votes_off))
            }
        },
    )
}

@Composable
private fun Quiet(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun VoteButton(works: Boolean, onClick: () -> Unit) {
    PillButton(
        stringResource(if (works) R.string.port_votes_works else R.string.port_votes_fails),
        if (works) Icons.Filled.ThumbUp else Icons.Filled.ThumbDown,
        onClick,
        Modifier,
        height = TOUCH,
    )
}

/** The device, the version of the port and the answer of one group of players, with how many they are. */
@Composable
private fun ReportLine(line: PortReportLine) {
    val device = line.name ?: line.model ?: when (line.device) {
        "quest" -> "Quest"
        "pico" -> "Pico"
        "samsung" -> "Samsung"
        "phone" -> stringResource(R.string.port_votes_phone)
        "tablet" -> stringResource(R.string.port_votes_tablet)
        else -> stringResource(R.string.port_votes_other)
    }
    val works = line.verdict == Verdict.WORKS.wire
    val answer = stringResource(if (works) R.string.port_votes_works else R.string.port_votes_fails)
    val version = line.version?.let { stringResource(R.string.port_votes_version, it) }
    Text(
        listOfNotNull(device, version, "$answer (${line.n})", line.day.ifEmpty { null }).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = if (works) PortColors.Verified else PortColors.Warning,
    )
}

/** How many lines the card shows: the most recent ones, as the relay orders them. */
private const val SHOWN_LINES = 12
