package app.gameport.feature.game

import androidx.compose.material.icons.outlined.FavoriteBorder
import app.gameport.core.designsystem.theme.BadRed
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.MenuViolet
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.theme.AchievementGold
import app.gameport.core.designsystem.theme.SharpnessPink
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material.icons.filled.Hardware
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.MenuGrid
import app.gameport.core.designsystem.component.MenuTile
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.component.SidePanel
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.designsystem.theme.NotificationOrange
import app.gameport.core.designsystem.theme.PerformanceTeal
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.model.stage

/** The controllers entry when the player forced the Steam Frame's controls. */
private val ControllerForcedColor = CompatOrange

/**
 * The menu of the game, in a panel that slides in from the right over the page: the pages of the game as tiles, then favorite and hide at the bottom. Entries are greyed while an
 * install goes on (they are there, they cannot be used yet).
 */
@Composable
internal fun GameMenu(
    open: Boolean,
    onClose: () -> Unit,
    content: GameUiState.Content,
    flags: GameFlags,
    actions: GameActions,
    dialogs: GameDialogsState,
    onTroubleshoot: () -> Unit,
    /** Null when Steam has given none for this game. */
    achievements: app.gameport.core.model.AchievementList?,
    savesInSync: Boolean = false,
) {
    val game = content.game
    val usable = flags.installed && !flags.busy && !flags.gone
    val vr = game.androidBuild?.isVr != false
    // A game that is not there yet has no saves, controls or options to open: only what concerns the game in the list remains. A game with no licence any more has none either.
    val gameEntries = (flags.installed || content.install.stage != null) && !flags.gone
    val white = Color.White

    fun tile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, tint: Color = white, badge: Color? = null, detail: String? = null, onClick: () -> Unit) =
        MenuTile(label, icon, { onClose(); onClick() }, tint, enabled, badge, detail)

    // What each entry holds now, under its name, where the page knows it.
    val savesNow = when {
        content.savesNotSynced -> stringResource(R.string.game_menu_saves_behind)
        savesInSync -> stringResource(R.string.game_menu_saves_ok)
        else -> null
    }
    val controllersNow = when {
        content.controllerFrame -> stringResource(R.string.game_menu_controllers_frame)
        content.controllerAutomatic -> stringResource(R.string.game_menu_controllers_auto)
        else -> null
    }
    val tuned = listOfNotNull(
        content.performanceResolution.takeIf { it != 0 }?.let { stringResource(R.string.game_perf_percent, it) },
        content.performanceRefresh.takeIf { it != 0 }?.let { stringResource(R.string.game_perf_rate, it) },
    ).joinToString(" · ").takeIf { it.isNotEmpty() }
    val adapted = stringResource(R.string.game_menu_adapted).takeIf { content.compatNotice }
    val items = stringResource(R.string.game_menu_items)
    val storeDetail = stringResource(R.string.game_menu_store_detail)
    val reportDetail = stringResource(R.string.game_menu_report_detail)

    val tiles = buildList {
        if (gameEntries) {
            // The saves on this device and on Steam do not agree: the page of the saves says which.
            add(tile(stringResource(R.string.saves_title), Icons.Filled.CloudSync, usable, KindBlue, badge = NotificationOrange.takeIf { content.savesNotSynced }, detail = savesNow, onClick = actions.onOpenSaves))
            if (content.controllerProfile) {
                val tint = when {
                    content.controllerFrame -> ControllerForcedColor
                    content.controllerAutomatic -> KindBlue
                    else -> MenuViolet
                }
                add(tile(stringResource(R.string.controllers_title), Icons.Filled.SportsEsports, usable, tint, detail = controllersNow, onClick = actions.onOpenControllers))
            }
            // The image size, the frame rate and the levels, on a device that lets GamePort ask for them.
            if (content.performanceDevice && vr && flags.installed) add(tile(stringResource(R.string.gameperf_button), Icons.Filled.Speed, usable, PerformanceTeal, detail = tuned, onClick = actions.onOpenPerformance))
            // The options that make a game work: orange as the compatibility labels, with a small mark when GamePort adapted the game by itself.
            if (content.vrDevice && vr) add(tile(stringResource(R.string.gamecompat_button), Icons.Filled.Build, usable, CompatOrange, CompatOrange.takeIf { content.compatNotice }, adapted) { actions.onCompatNoticeSeen(); actions.onOpenCompat() })
            if (achievements != null) add(tile(stringResource(R.string.achievements_title), Icons.Filled.EmojiEvents, true, AchievementGold, detail = "${achievements.unlockedCount} / ${achievements.total}", onClick = actions.onOpenAchievements))
            // A game that has a Workshop on Steam: its page opens here, with the account already signed in.
            if (game.androidBuild?.hasWorkshop == true) add(tile(stringResource(R.string.workshop_button), Icons.Filled.Hardware, usable, OkGreen, detail = items, onClick = actions.onOpenWorkshop))
            add(tile(stringResource(R.string.game_menu_reviews), Icons.Filled.Groups, true, SharpnessPink, onClick = { dialogs.compat = true }))
            add(tile(stringResource(R.string.game_menu_report), Icons.Filled.BugReport, flags.installed && !flags.gone, BadRed, detail = reportDetail, onClick = { dialogs.report = true }))
            // The seated option and the height, which sit in the settings of the game: opened straight on them.
            if (content.vrDevice && vr && flags.installed) add(tile(stringResource(R.string.game_settings_comfort), Icons.Filled.EventSeat, usable, onClick = actions.onOpenComfort))
            // A flat game has no VR patches to check, and a game that is not installed has no files.
            if (vr && flags.installed) add(tile(stringResource(R.string.troubleshoot_button), Icons.Filled.Healing, usable, onClick = onTroubleshoot))
        }
        // The page of the game in the shop of the application: for any game, installed or not.
        add(tile(stringResource(R.string.game_open_store), Icons.Filled.Storefront, true, KindBlue, detail = storeDetail, onClick = actions.onOpenStore))
    }
    SidePanel(
        open = open,
        title = stringResource(R.string.game_actions),
        closeLabel = stringResource(R.string.game_actions_close),
        onClose = onClose,
        buttons = {
            val half = Modifier.weight(1f).heightIn(min = 48.dp)
            val padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            GlassButton(onClick = actions.onToggleFavorite, modifier = half, contentPadding = padding) {
                FooterLabel(if (content.favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, stringResource(R.string.game_menu_favorite), if (content.favorite) DangerRed else white)
            }
            // Hiding has the colour it has in the menu of a cover and asks first; showing again keeps the usual one.
            GlassButton(onClick = { onClose(); if (content.hidden) actions.onSetHidden(false) else dialogs.hide = true }, modifier = half, contentPadding = padding) {
                FooterLabel(
                    if (content.hidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    stringResource(if (content.hidden) R.string.game_show_again else R.string.game_menu_hide),
                    white,
                )
            }
            if (flags.installed && !flags.busy) {
                PillButton(stringResource(R.string.game_settings_uninstall), Icons.Filled.Delete, { onClose(); dialogs.uninstall = true }, half, ButtonKind.DESTRUCTIVE)
            }
        },
    ) {
        MenuGrid(tiles)
    }
}

@Composable
private fun FooterLabel(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    // A long word goes to a second line rather than being cut.
    Text(label, textAlign = TextAlign.Center)
}
