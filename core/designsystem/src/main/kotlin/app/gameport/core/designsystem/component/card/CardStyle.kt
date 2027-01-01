package app.gameport.core.designsystem.component.card

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The colours of the game cards, on covers, banners and rows alike. */
object CardColors {
    val Ready = Color(0xFF66BB6A)
    val Works = Color(0xFF7ADB86)
    val Warning = Color(0xFFFFB74D)
    val Patch = Color(0xFFFF9800)
    val Problem = Color(0xFFFF8A65)
    val Fails = Color(0xFFFF8A8F)
    val Info = Color(0xFF6CC0FF)
    val Neutral = Color(0xFFCFD6EA)
    val Gold = Color(0xFFFFD43B)
    val Sale = Color(0xFF3EE58F)
    val SaleInk = Color(0xFF06210F)
    val Wished = Color(0xFFFF5A5F)
    val Light = Color(0xFFF1F2F6)
    val LightInk = Color(0xFF171B28)

    /** The dark backings that keep a mark readable over any picture. */
    val MarkFill = Color(0xC70A0C14)
    val TagFill = Color(0xCC0C0E18)
    val NewFill = Color(0xD91E6EC8)
    val ButtonFill = Color(0x8C0C0E18)
    val ButtonEdge = Color(0xB3FFFFFF)

    /** The end of the shades laid over the foot of a highlighted card. */
    val Night = Color(0xFF080A14)
}

/** The shades of the cards over their pictures. */
object CardShades {
    val libraryRest = Brush.verticalGradient(0.48f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))
    val portRest = Brush.verticalGradient(0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f))
    val portOpen = Brush.verticalGradient(0.30f to Color.Transparent, 1f to CardColors.Night.copy(alpha = 0.9f))
    val store = Brush.verticalGradient(0.40f to Color.Transparent, 1f to CardColors.Night.copy(alpha = 0.9f))
    val banner = Brush.verticalGradient(0.35f to Color.Transparent, 1f to CardColors.Night.copy(alpha = 0.82f))
}

/** The cover width the sizes of the mockup are drawn for. */
val COVER_DESIGN_WIDTH = 140.dp

/** The banner width the sizes of the mockup are drawn for. */
val BANNER_DESIGN_WIDTH = 296.dp

/** Under this width a cover keeps its name and its buttons only. */
val COMPACT_COVER = 120.dp

/** How long a card stays highlighted before the network is asked about its game. */
const val HIGHLIGHT_DWELL_MS = 300L
