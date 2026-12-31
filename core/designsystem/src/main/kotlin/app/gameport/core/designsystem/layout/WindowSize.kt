package app.gameport.core.designsystem.layout

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Dimens

/** The size of the window of the app. A layout follows it and nothing else, never the model of the device. */
class WindowSize(val width: Dp, val height: Dp) {
    /** A phone held upright: one column. */
    val compact: Boolean get() = width < Dimens.CompactWidth
}

@Composable
fun windowSize(): WindowSize = LocalConfiguration.current.let { WindowSize(it.screenWidthDp.dp, it.screenHeightDp.dp) }

/** The width of the cover of a detail page: three small pictures beside it make it as wide as the main action under them. */
val WindowSize.detailCoverWidth: Dp
    get() = 136.dp
