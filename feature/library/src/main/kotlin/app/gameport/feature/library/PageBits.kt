package app.gameport.feature.library

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sync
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
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.PillTabs
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.Art
import app.gameport.core.model.ScanProgress

/** The margin at the sides of a page, narrower on a phone. */
@Composable
internal fun pageSide(): Dp = app.gameport.core.designsystem.theme.pageSide(LocalConfiguration.current.screenWidthDp.dp)

@Composable
internal fun isCompactWindow(): Boolean = LocalConfiguration.current.screenWidthDp < Dimens.CompactWidth.value

/** The artwork behind a page: the weaker [strength] is, the darker and blurrier it gets. */
@Composable
internal fun Backdrop(art: Art?, strength: Int) {
    // 50 is the look the library always had; below it the art is dimmed more and blurred, above it clearer.
    val dim = ((100 - strength) / 50f).coerceAtLeast(0.1f)
    val blur = (((50 - strength).coerceAtLeast(0)) * 0.4f).dp
    Crossfade(targetState = art, label = "backdrop", modifier = Modifier.fillMaxSize()) { shown ->
        if (shown != null) {
            GameImage(art = shown, contentDescription = null, modifier = Modifier.fillMaxSize().blur(blur))
        }
    }
    fun shade(alpha: Float) = Color(0xFF101418).copy(alpha = (alpha * dim).coerceIn(0f, 1f))
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to shade(0.8f), 0.45f to shade(0.4f), 1f to shade(0.95f))))
}

/** The VR / flat tabs, shared by the header of the home and the toolbar of the library. */
@Composable
internal fun KindTabs(tab: LibraryTab, onTabSelected: (LibraryTab) -> Unit, modifier: Modifier = Modifier, height: Dp = Dimens.Control) {
    PillTabs(
        labels = listOf(stringResource(R.string.library_tab_vr), stringResource(R.string.library_tab_flat)),
        selectedIndex = tab.ordinal,
        onSelect = { onTabSelected(LibraryTab.entries[it]) },
        height = height,
        modifier = modifier.width(TABS_WIDTH),
    )
}

private val TABS_WIDTH = 132.dp

/** How far the reading of the account has come. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScanStatus(scan: ScanProgress?, modifier: Modifier = Modifier) {
    FlowRow(
        modifier.glass(Shapes.Card).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val centred = Modifier.align(Alignment.CenterVertically)
        Icon(Icons.Filled.Sync, contentDescription = null, modifier = centred.size(16.dp))
        Text(stringResource(R.string.library_scanning), modifier = centred, style = MaterialTheme.typography.bodySmall)
        val bar = centred.width(120.dp)
        if (scan != null && scan.total > 0) {
            LinearProgressIndicator(progress = { scan.done.toFloat() / scan.total }, modifier = bar)
            // What the bar counts, so a long scan says where it is.
            Text(stringResource(R.string.library_scan_progress, scan.done, scan.total), modifier = centred, style = MaterialTheme.typography.labelSmall)
        } else {
            LinearProgressIndicator(bar)
        }
    }
}

/** Why a list of games has nothing. */
internal fun emptyMessage(state: LibraryUiState.Content): Int = when {
    state.isScanning -> R.string.library_scanning
    state.libraryIsEmpty -> R.string.library_empty
    else -> R.string.library_no_match
}

/** A ring around what the pointer or the gamepad is on. */
internal fun Modifier.focusRing(shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val ring = if (focused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier
    onFocusChanged { focused = it.hasFocus }.then(ring)
}
