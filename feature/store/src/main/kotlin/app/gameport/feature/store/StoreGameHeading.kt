package app.gameport.feature.store

import app.gameport.core.designsystem.component.CoverChip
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
    FlowRow(Modifier.tourTarget(TourIds.STOREGAME_LABELS), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Rating(app)
        CoverChip(
            stringResource(
                when (app.vrMode) {
                    "only" -> R.string.storegame_vr_only
                    "supported" -> R.string.storegame_vr_supported
                    else -> R.string.storegame_flat
                },
            ),
            accent = if (app.vr) KindBlue else null,
        )
        app.unavailableLabel()?.let { CoverChip(stringResource(it), accent = CompatOrange) }
        when (app.frame) {
            "verified" -> CoverChip(stringResource(R.string.storegame_frame_verified), accent = OkGreen)
            "playable" -> CoverChip(stringResource(R.string.storegame_frame_playable), accent = CompatOrange)
            "unsupported" -> CoverChip(stringResource(R.string.storegame_frame_unsupported), accent = HideRed)
        }
        when (app.deck) {
            "verified" -> CoverChip(stringResource(R.string.storegame_deck_verified), accent = OkGreen)
            "playable" -> CoverChip(stringResource(R.string.storegame_deck_playable), accent = CompatOrange)
            "unsupported" -> CoverChip(stringResource(R.string.storegame_deck_unsupported), accent = HideRed)
        }
        content.players?.let { VerdictChip(it.level, it.device, small = true) }
        if (content.owned) CoverChip(stringResource(R.string.store_owned), accent = KindBlue, leading = { Icon(Icons.Filled.VideogameAsset, contentDescription = null, tint = KindBlue, modifier = Modifier.size(12.dp)) })
    }
}

/** Who made the game, and the word about its multiplayer part. */
@Composable
internal fun StoreGameByline(app: AndroidApp) {
    val makers = (app.developer + app.publisher).distinct().joinToString(" \u00b7 ")
    if (makers.isNotEmpty()) Text(makers, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // A game with a multiplayer or co-op part: its online side does not work on these devices for now, and the game itself may not even start.
    if (app.modes.any { it == "multi" || it == "coop" }) {
        NoticeBlock(listOf(NoticeLine(stringResource(R.string.storegame_multi_warning_detail), title = stringResource(R.string.storegame_multi_warning))))
    }
}
