package app.gameport.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The sizes that come back from page to page. A size used once stays where it is used. */
/** The margin at each side of a page [width] wide. */
fun pageSide(width: Dp): Dp = if (width < Dimens.CompactWidth) Dimens.PageSideCompact else Dimens.PageSide

object Dimens {
    /** Below this width a window is laid out as a phone: navigation at the bottom. */
    val CompactWidth = 600.dp

    /** Margins of a page: the bottom one is the same as the top one, on every page that scrolls. */
    val PageSide = 24.dp
    val PageSideCompact = 12.dp
    val PageTop = 12.dp
    val PageBottom = 12.dp
    val BlockGap = 12.dp

    /** The height of a pill button, and of any button beside it. */
    val Control = 40.dp
    val ControlSmall = 32.dp

    val Header = 56.dp
    val HeaderCompact = 52.dp
    val HeaderButton = 40.dp
    val HeaderButtonCompact = 36.dp
    val BottomBar = 64.dp

    /** Width of the panels that open from the header (notifications, filters, menu). */
    val PanelWidth = 400.dp
}

/** The corners of the interface: commands are pills, only cards keep a corner. */
object Shapes {
    val Pill = RoundedCornerShape(50)
    val Card = RoundedCornerShape(20.dp)
    val Window = RoundedCornerShape(22.dp)
    val Row = RoundedCornerShape(14.dp)
    val Cover = RoundedCornerShape(10.dp)
}
