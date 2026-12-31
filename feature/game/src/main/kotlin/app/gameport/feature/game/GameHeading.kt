package app.gameport.feature.game

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.AttentionBadge
import app.gameport.core.designsystem.component.BackdropMenu
import app.gameport.core.designsystem.component.BackdropMenuItem
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.QuestionBadge
import app.gameport.core.designsystem.component.UpdateBadge
import app.gameport.core.designsystem.layout.liftedShadow
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.AppKind
import app.gameport.core.model.GameIssue
import app.gameport.core.model.Ownership
import app.gameport.core.model.needsAttention

/** The cover of the game, floating above the page, with its marks. */
@Composable
internal fun GameCover(content: GameUiState.Content) {
    val game = content.game
    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).liftedShadow(10.dp)) {
        GameImage(art = game.capsuleArt, contentDescription = game.name, modifier = Modifier.fillMaxSize().clip(Shapes.Cover))
        // A faint sheen across the top left, as light on a glossy card.
        Box(Modifier.fillMaxSize().clip(Shapes.Cover).background(Brush.linearGradient(0f to Color.White.copy(alpha = 0.16f), 0.45f to Color.Transparent)))
        if (content.install is app.gameport.core.model.InstallState.Installed) {
            // Orange for what needs attention, blue for a question, green when the only news is an update.
            val attention = content.issues.any { it.needsAttention }
            val question = GameIssue.ReinstallMayHelp in content.issues
            val update = GameIssue.UpdateAvailable in content.issues
            if (attention || question || update) {
                Row(Modifier.align(Alignment.TopStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (attention) AttentionBadge(size = 22.dp)
                    if (question) QuestionBadge(size = 22.dp)
                    if (update) UpdateBadge(size = 22.dp)
                }
            }
        }
    }
}

/** The labels under the title: VR or flat, whose copy, demo or playtest, and what is known about the game. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GamePills(content: GameUiState.Content, flags: GameFlags, onFamilyChosen: (Long) -> Unit, onCompat: () -> Unit) {
    val game = content.game
    FlowRow(Modifier.tourTarget(TourIds.GAME_LABELS), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        // The VR / flat label only means something where VR exists.
        game.androidBuild?.isVr?.takeIf { content.vrDevice }?.let { vr ->
            GlassChip(stringResource(if (vr) R.string.game_kind_vr else R.string.game_kind_flat))
        }
        // No licence any more: neither owned nor shared, a message says it.
        if (!flags.gone) {
            val family = content.family
            if (family == null) GlassChip(stringResource(if (game.ownership == Ownership.OWNED) R.string.game_owned else R.string.game_family_shared))
            else FamilyChip(family, onFamilyChosen)
        }
        when (game.kind) {
            AppKind.DEMO -> GlassChip(stringResource(R.string.game_kind_demo), accent = KindBlue)
            AppKind.BETA -> GlassChip(stringResource(R.string.game_kind_beta), accent = KindBlue)
            AppKind.GAME -> Unit
        }
        CompatChips(content.compat, content.incompatible, onClick = onCompat)
    }
}

/** Several people of the family have the game: the label opens the list of them, and the one picked stays picked. */
@Composable
private fun FamilyChip(family: FamilyView, onFamilyChosen: (Long) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Box {
        val used = family.used
        GlassChip(
            when {
                used?.isMe == true -> stringResource(R.string.game_owned)
                used?.name != null -> stringResource(R.string.game_family_shared_by, used.name!!)
                else -> stringResource(R.string.game_family_shared)
            },
            onClick = { picking = true },
            trailing = { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
        BackdropMenu(expanded = picking, onDismissRequest = { picking = false }) {
            family.members.forEach { member ->
                BackdropMenuItem(
                    label = when {
                        member.isMe -> stringResource(R.string.game_family_use_mine)
                        member.name != null -> stringResource(R.string.game_family_use_of, member.name!!)
                        else -> stringResource(R.string.game_family_member)
                    },
                    onClick = { picking = false; onFamilyChosen(member.accountId) },
                    selected = member.accountId == family.usedId,
                )
            }
        }
    }
}
