package app.gameport.core.designsystem.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The sizes that come back from page to page. A size used once stays where it is used. */
/** The margin at each side of a page [width] wide. */
fun pageSide(width: Dp): Dp = if (width < Dimens.CompactWidth) Dimens.PageSideCompact else Dimens.PageSide

/** The room the bar at the bottom of a narrow window takes over the pages: they run behind it, and end above it. */
val LocalBottomBarRoom = staticCompositionLocalOf { 0.dp }

object Dimens {
    /** Below this width a window is laid out as a phone: navigation at the bottom. */
    val CompactWidth = 600.dp

    /** Margins of a page: the bottom one is the same as the top one, on every page that scrolls. */
    val PageSide = 18.dp
    val PageSideCompact = 10.dp
    val PageTop = 12.dp
    val PageBottom: Dp @Composable @ReadOnlyComposable get() = PageTop + LocalBottomBarRoom.current
    val BlockGap = 12.dp
    /** The margin above and below the page of a game or of a port, and the room between its blocks. */
    val DetailTop = 16.dp
    val DetailGap = 16.dp

    /** The height of a pill button, and of any button beside it. */
    val Control = 44.dp

    /** The air between a pill and what is filled inside it: the chosen entry of a menu or of a switch, the share off of a price. The same everywhere. */
    val PillAir = 3.dp

    /** A choice among others in a window of filters, lower than a control so that the window holds all of its groups. */
    val ChoiceHeight = 32.dp
    /** The one main action of a page: full width on a phone. */
    val MainActionHeight = 64.dp
    val MainActionWidth = 259.dp
    val ControlSmall = 32.dp

    val Header = 70.dp
    val HeaderCompact = 52.dp
    /** The header sits a little low in its height: this much room is above what it holds. */
    val HeaderTop = 10.dp
    val HeaderSide = 20.dp
    val HeaderButton = 40.dp
    /** In a window between a phone and a wide one (a headset), the header is tighter so that everything keeps its icon on one line. */
    val HeaderButtonNarrow = 38.dp
    val HeaderSideNarrow = 18.dp
    val HeaderWide = 900.dp
    val HeaderButtonCompact = 32.dp
    val BottomBar = 64.dp

    /** Width of the panels that open from the header (notifications, filters, menu). */
    val PanelWidth = 400.dp

    /** Where a window over the page hangs: its top, and its margin at the right. */
    val WindowTop = 70.dp
    val WindowSide = 20.dp
    val WindowTopCompact = 60.dp
    val WindowSideCompact = 10.dp
}

/** The corners of the interface: commands are pills, only cards keep a corner. */
object Shapes {
    val Pill = RoundedCornerShape(50)
    val Card = RoundedCornerShape(20.dp)
    val AlertRow = RoundedCornerShape(16.dp)
    val Window = RoundedCornerShape(22.dp)
    val Row = RoundedCornerShape(14.dp)
    val Cover = RoundedCornerShape(14.dp)
    val Banner = RoundedCornerShape(16.dp)
}
