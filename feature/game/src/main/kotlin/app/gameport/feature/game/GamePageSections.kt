package app.gameport.feature.game

import app.gameport.core.designsystem.component.durationText
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.ContentCard
import app.gameport.core.designsystem.component.CoverChip
import app.gameport.core.designsystem.component.MetaItem
import app.gameport.core.designsystem.component.NoticeBlock
import app.gameport.core.designsystem.component.NoticeLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.theme.MenuViolet
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.model.Art
import app.gameport.core.model.SteamImages

/** The longest line the text about a game keeps. */
private val ABOUT_MAX_WIDTH = 890.dp

/** The narrowest and the widest a card of extra content is. */
private val CARD_MIN_WIDTH = 165.dp
private val CARD_MAX_WIDTH = 207.dp
private val CARD_GAP = 11.dp

/** When the game was last played, how long that session was and how long it took to start, and when its saves were last in step with Steam. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GameRecent(flags: GameFlags, page: GamePageExtras, lastRun: LastRun?) {
    if (!flags.installed || (page.lastPlayed == null && page.savesSynced == null)) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        page.lastPlayed?.let { MetaItem(Icons.Outlined.Schedule, stringResource(R.string.game_last_played), ago(it)) }
        if (lastRun != null && lastRun.seconds > 0) {
            val length = if (lastRun.seconds < 60) stringResource(R.string.game_run_seconds, lastRun.seconds) else durationText(lastRun.seconds / 60)
            MetaItem(Icons.Outlined.Timer, stringResource(R.string.game_last_session), length)
        }
        if (lastRun != null && lastRun.stats.startupSeconds >= 0) {
            MetaItem(Icons.Outlined.Timer, stringResource(R.string.game_run_start), stringResource(R.string.game_run_seconds, lastRun.stats.startupSeconds))
        }
        page.savesSynced?.let { MetaItem(Icons.Outlined.Save, stringResource(R.string.game_saves_synced), ago(it), tint = OkGreen) }
    }
}

@Composable
private fun ago(millis: Long): String =
    DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

/** What the game is, for one that is not installed yet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AboutGame(page: GamePageExtras) {
    if (page.summary == null && page.tags.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(stringResource(R.string.game_about_title), icon = Icons.Outlined.Info, color = KindBlue)
        page.summary?.let { Text(it, Modifier.widthIn(max = ABOUT_MAX_WIDTH), style = MaterialTheme.typography.bodyMedium) }
        if (page.tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                page.tags.forEach { CoverChip(it) }
            }
        }
    }
}

/** What the cards of extra content ask. */
internal class ContentActions(val install: (Int) -> Unit = {}, val remove: (Int) -> Unit = {}, val dismissError: () -> Unit = {}, val view: (Int, String) -> Unit = { _, _ -> })

/** The extra content of an installed game: what the account has, to install or remove, then what the shop sells besides. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GameContentSection(page: GamePageExtras, actions: ContentActions) {
    val owned = page.content.items
    if (owned.isEmpty() && page.notOwned.isEmpty()) return
    val context = LocalContext.current
    val work = page.content.work
    val busy = work != null && work.error == null
    val installed = owned.count { it.installed }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            stringResource(R.string.game_content_title),
            icon = Icons.Outlined.Extension,
            color = MenuViolet,
            count = if (owned.isEmpty()) null else stringResource(R.string.achievements_count, installed, owned.size),
            progress = if (owned.isEmpty()) null else installed.toFloat() / owned.size,
        )
        work?.error?.let { error ->
            NoticeBlock(
                listOf(NoticeLine(stringResource(R.string.extra_failed, error), dot = DangerRed, actions = lineActions { PillButton(stringResource(R.string.issue_dismiss), Icons.Filled.Close, actions.dismissError) })),
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = ((maxWidth + CARD_GAP) / (CARD_MIN_WIDTH + CARD_GAP)).toInt().coerceAtLeast(2)
            val card = Modifier.width(((maxWidth - CARD_GAP * (columns - 1)) / columns).coerceAtMost(CARD_MAX_WIDTH) - 1.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(CARD_GAP), verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                owned.forEach { item ->
                    val working = work?.takeIf { it.dlcAppId == item.appId && it.error == null }
                    ContentCard(
                        art = Art(page.contentPictures[item.appId] ?: SteamImages.asset(item.appId, "header.jpg")),
                        name = item.name,
                        status = when {
                            working?.removing == true -> stringResource(R.string.extra_removing)
                            working != null -> stringResource(R.string.extra_downloading, (working.progress * 100).toInt())
                            item.installed && !item.removable -> stringResource(R.string.extra_with_game)
                            item.installed -> stringResource(R.string.extra_installed)
                            else -> stringResource(R.string.game_content_owned, Formatter.formatFileSize(context, item.downloadBytes))
                        },
                        statusColor = if (item.installed && working == null) OkGreen else androidx.compose.ui.graphics.Color.Unspecified,
                        modifier = card,
                        progress = working?.takeIf { !it.removing }?.progress,
                        button = if (item.installed && !item.removable) null else { place ->
                            if (item.installed) PillButton(stringResource(R.string.extra_remove), Icons.Filled.Delete, { actions.remove(item.appId) }, place, ButtonKind.DESTRUCTIVE, enabled = !busy, height = Dimens.ControlSmall)
                            else PillButton(stringResource(R.string.extra_install), Icons.Filled.Download, { actions.install(item.appId) }, place, ButtonKind.PRIMARY, enabled = !busy, height = Dimens.ControlSmall)
                        },
                    )
                }
                page.notOwned.forEach { item ->
                    ContentCard(
                        art = Art(item.image ?: SteamImages.asset(item.appId, "header.jpg")),
                        name = item.name,
                        status = stringResource(R.string.game_content_not_owned),
                        modifier = card,
                        dimmed = true,
                        button = { place -> PillButton(stringResource(R.string.game_content_view), Icons.Outlined.Storefront, { actions.view(item.appId, item.name) }, place, height = Dimens.ControlSmall) },
                    )
                }
            }
        }
    }
}
