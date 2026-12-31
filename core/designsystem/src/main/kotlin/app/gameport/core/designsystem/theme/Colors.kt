package app.gameport.core.designsystem.theme

import androidx.compose.ui.graphics.Color

// The fixed colours of the interface. The accent and the gradient are the player's: see Theme.

/** The writing of the interface, and the dark writing on a light fill. */
val Ink = Color(0xFFEEF1FA)
val InkMuted = Color(0xFFC3CADD)
val InkOnLight = Color(0xFF1B2030)

/** A plain red for destructive actions; the theme's error colour turns pink in dark mode. */
val DangerRed = Color(0xFFD32F2F)
val OnDangerRed = Color.White

/** Hiding a game is a removal from view, so it is red, but softer than [DangerRed]. */
val HideRed = Color(0xFFE57373)

/** The orange of everything that is about compatibility. */
val CompatOrange = Color(0xFFFFB74D)

/** The colour of the number on a bell, and of a line that is new. */
val NotificationOrange = Color(0xFFFF9800)

/** The colour of Discord's own brand. */
val DiscordBlurple = Color(0xFF5865F2)

/**
 * The one glass of the interface. Three strengths of the same surface, all driven by the glass transparency of the theme: the card of a block, the control standing alone (header,
 * secondary button) and the window over a page (dialog, panel, menu).
 */
val GlassFill = Color.White.copy(alpha = 0.08f)

/** The blue of a demo or a playtest: not the full game. Soft and slightly see-through, like the other labels. */
val KindBlue = Color(0xFF4FA8E8)

/** The fine line around a card, then the one around a control or a window. */
val GlassBorder = Color.White.copy(alpha = 0.14f)

val GlassBorderStrong = Color.White.copy(alpha = 0.22f)

/** A divider, or the outline of a row inside a window. */
val GlassLine = Color.White.copy(alpha = 0.18f)

/** What went well: works, owned, installed. The same green on every screen. */
val OkGreen = Color(0xFF3EE58F)

/** Something to look at, then something wrong. */
val WarnAmber = Color(0xFFFFB020)
val BadRed = Color(0xFFFF5A66)

/** The files of a port, in its section and on their cards. */
val PortTeal = Color(0xFF4FD8C4)

/** The green of a saving: a price that is good. */
val MintGreen = Color(0xFF7BD389)

/** The dots of the message block of a page. */
val MessageWarning = Color(0xFFFFC14D)
val MessageInfo = Color(0xFF6CC0FF)
val MessageBlocking = Color(0xFFFF6470)

/** The mark of the controllers in a game's menu. */
val MenuViolet = Color(0xFFB98CFF)
