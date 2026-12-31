package app.gameport.feature.store

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.component.SectionTab
import app.gameport.core.designsystem.component.SectionTabs
import app.gameport.core.designsystem.theme.MenuViolet
import app.gameport.core.model.AndroidApp

private enum class StoreGameTab { OVERVIEW, EXTRA }

/**
 * What the game is and its extra content, one at a time. The extra content has its tab while the shop is asked and when it lists some; with the overview alone there is no tab.
 * No achievements here: Steam refuses to give them for a game the account does not have.
 */
@Composable
internal fun StoreGameTabs(
    content: StoreGameUiState.Content,
    app: AndroidApp,
    dlc: StoreGameViewModel.DlcState,
    dlcAdds: Map<Int, StoreGameViewModel.DlcAdd>,
    onAddDlc: (Int) -> Unit,
    onOpenSteam: (url: String, title: String) -> Unit,
) {
    var chosen by rememberSaveable { mutableStateOf(StoreGameTab.OVERVIEW) }
    val shown = listOfNotNull(
        StoreGameTab.OVERVIEW,
        StoreGameTab.EXTRA.takeIf { dlc.loading || dlc.items.isNotEmpty() },
    )
    val tab = chosen.takeIf { it in shown } ?: StoreGameTab.OVERVIEW
    if (shown.size > 1) {
        val tabs = shown.map {
            when (it) {
                StoreGameTab.OVERVIEW -> SectionTab(stringResource(R.string.storegame_tab_overview), Icons.Outlined.Image)
                StoreGameTab.EXTRA -> SectionTab(stringResource(R.string.storegame_dlc_title), Icons.Outlined.Extension, MenuViolet)
            }
        }
        SectionTabs(tabs, shown.indexOf(tab), { chosen = shown[it] })
    }
    when (tab) {
        StoreGameTab.OVERVIEW -> {
            StoreGameSummary(content.summary, content.tags)
            StoreGameDetails(app)
        }
        StoreGameTab.EXTRA -> {
            SectionHeader(
                stringResource(R.string.storegame_dlc_title),
                icon = Icons.Outlined.Extension,
                color = MenuViolet,
                countBeside = true,
                count = if (dlc.loading) null else "${dlc.items.count { it.hasBeenAdded(dlc.owned, dlcAdds) }} / ${dlc.items.size}",
            )
            if (dlc.loading) DlcSkeleton() else DlcList(dlc.items, dlc.owned, dlcAdds, onAddDlc, onOpenSteam)
        }
    }
}
