package app.gameport.feature.store

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.outlined.Vrpano
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.NoticeBlock
import app.gameport.core.designsystem.component.NoticeLine
import app.gameport.core.designsystem.component.VerdictChip
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.HideRed
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.model.AndroidApp

/** The labels under the title: what people think, how it is played, what Valve and the players say of it, and whether the account has it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoreGamePills(content: StoreGameUiState.Content, app: AndroidApp) {
    FlowRow(
        Modifier.tourTarget(TourIds.STOREGAME_LABELS),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Rating(app)
        Validation(app.frame, R.string.storegame_frame_short, R.string.storegame_frame_playable, R.string.storegame_frame_unsupported)
        Validation(app.deck, R.string.storegame_deck_short, R.string.storegame_deck_playable, R.string.storegame_deck_unsupported)
        Label(
            stringResource(
                when (app.vrMode) {
                    "only" -> R.string.storegame_vr_only
                    "supported" -> R.string.storegame_vr_supported
                    else -> R.string.storegame_flat
                },
            ),
            icon = if (app.vr) Icons.Outlined.Vrpano else null,
        )
        app.unavailableLabel()?.let { Label(stringResource(it), accent = CompatOrange) }
        content.players?.let { VerdictChip(it.level, it.device, small = true) }
        if (content.owned) Label(stringResource(R.string.store_owned), accent = KindBlue, icon = Icons.Filled.VideogameAsset)
    }
}

/** What Valve says of the game on one of its devices; nothing when it has not looked at it. */
@Composable
private fun Validation(level: String?, verified: Int, playable: Int, unsupported: Int) {
    when (level) {
        "verified" -> Label(stringResource(verified), accent = OkGreen, icon = Icons.Filled.Check)
        "playable" -> Label(stringResource(playable), accent = CompatOrange)
        "unsupported" -> Label(stringResource(unsupported), accent = HideRed)
    }
}

@Composable
private fun Label(text: String, accent: Color? = null, icon: ImageVector? = null) {
    GlassChip(
        text,
        accent = accent,
        contentColor = accent ?: Color.White,
        leading = icon?.let { { Icon(it, contentDescription = null, tint = accent ?: Color.White, modifier = Modifier.size(14.dp)) } },
        textStyle = MaterialTheme.typography.labelMedium,
        verticalPadding = 5.dp,
        horizontalPadding = 10.dp,
    )
}

/** Who made the game. */
@Composable
internal fun StoreGameByline(app: AndroidApp) {
    val makers = (app.developer + app.publisher).distinct().joinToString(" \u00b7 ")
    if (makers.isNotEmpty()) Text(makers, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The word about the multiplayer part of a game: its online side does not work on these devices for now, and the game itself may not even start. */
@Composable
internal fun StoreGameMultiplayerNote(app: AndroidApp) {
    if (app.modes.none { it == "multi" || it == "coop" }) return
    NoticeBlock(listOf(NoticeLine(stringResource(R.string.storegame_multi_warning_detail), title = stringResource(R.string.storegame_multi_title), icon = Icons.Outlined.Group)))
}
