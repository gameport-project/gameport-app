package app.gameport.feature.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SidePanel

/** Under this width of the window the groups stand one under the other instead of two by two. */
private val TWO_COLUMNS_WIDTH = 300.dp

/** Every filter of the store: the groups two by two, with the number of games left on the button that closes. */
@Composable
internal fun StoreFilterPanel(open: Boolean, state: StoreUiState.Content, actions: StoreActions, onClose: () -> Unit) {
    SidePanel(
        open = open,
        title = stringResource(R.string.store_filters_title),
        closeLabel = stringResource(R.string.store_close),
        onClose = onClose,
        buttons = {
            PillButton(stringResource(R.string.store_reset), Icons.Filled.Refresh, actions.onReset, Modifier.weight(1f), enabled = !state.filters.isEmpty, height = BUTTON_HEIGHT)
            PillButton(
                pluralStringResource(R.plurals.store_show_games, state.apps.size, state.apps.size), Icons.Filled.Check, onClose, Modifier.weight(1f),
                kind = ButtonKind.PRIMARY, height = BUTTON_HEIGHT,
            )
        },
    ) {
        val groups = storeFilterGroups(state, actions)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= TWO_COLUMNS_WIDTH) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                groups.chunked(columns).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        line.forEach { group -> Column(Modifier.weight(1f)) { group() } }
                        repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (state.kept) {
            PillButton(stringResource(R.string.store_kept), Icons.Filled.Check, actions.onKeepToggled, Modifier.fillMaxWidth(), kind = ButtonKind.PRIMARY, height = BUTTON_HEIGHT)
        } else {
            PillButton(stringResource(R.string.store_keep), Icons.Filled.BookmarkAdd, actions.onKeepToggled, Modifier.fillMaxWidth(), enabled = !state.filters.isEmpty, height = BUTTON_HEIGHT)
        }
    }
}

private val BUTTON_HEIGHT = 36.dp
