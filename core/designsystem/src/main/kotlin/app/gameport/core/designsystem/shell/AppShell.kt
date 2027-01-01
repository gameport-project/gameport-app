package app.gameport.core.designsystem.shell

import androidx.compose.ui.unit.Dp
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.icon.GamePortLogo
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.controlGlass
import android.view.KeyEvent
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.ui.graphics.Brush
import app.gameport.core.designsystem.component.AppBackdrop
import app.gameport.core.designsystem.theme.LocalBackdropColors
import dev.chrisbanes.haze.hazeSource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.width
import app.gameport.core.designsystem.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A section of the app in the navigation. [modifier] is for the anchor of a tour. */
data class ShellNavItem(val label: String, val icon: ImageVector, val selected: Boolean, val onClick: () -> Unit, val modifier: Modifier = Modifier)

/** Below this width the four sections do not fit in the header beside its buttons: they go to the bottom. */
private const val NAV_BOTTOM_BELOW_DP = 720

/**
 * The frame around every page: the picture behind the whole window, the header (logo or back arrow, navigation, [tools]) and, on a narrow window, the navigation at the bottom
 * instead, then the window a page opened over all of it. With [visible] false it is nothing but its [content]. The content is never composed anew when the frame comes or goes.
 */
@Composable
fun AppShell(
    visible: Boolean,
    state: ShellState,
    nav: List<ShellNavItem>,
    tools: @Composable RowScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    val width = LocalConfiguration.current.screenWidthDp
    val compact = width < Dimens.CompactWidth.value
    val bottomNav = width < NAV_BOTTOM_BELOW_DP
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    // A window blurs the whole page behind it. The page is only recorded for that while a window is open: recording it at every frame is costly.
    val pageHaze = state.pageHaze
    val windowShown = remember { MutableTransitionState(false) }
    CompositionLocalProvider(LocalShellState provides state, LocalShellHeader provides visible, LocalPageHaze provides pageHaze) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().then(if (state.windows.isNotEmpty() || windowShown.currentState || state.openMenus > 0) Modifier.hazeSource(pageHaze) else Modifier)) {
                val colors = LocalBackdropColors.current.toList()
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(colors))) {
                    if (visible) {
                        val named = state.arts.lastOrNull { it.value != null }?.value
                        SideEffect { if (named != null) state.art = named }
                        AppBackdrop(named ?: state.art)
                    }
                }
                Column(
                    Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                        val keys = state.shoulders.lastOrNull()?.value
                        if (!visible || keys == null || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key.nativeKeyCode) {
                            KeyEvent.KEYCODE_BUTTON_L1 -> keys.first().let { true }
                            KeyEvent.KEYCODE_BUTTON_R1 -> keys.second().let { true }
                            else -> false
                        }
                    },
                ) {
                    if (visible) {
                        Box(Modifier.fillMaxWidth().windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                            HeaderBar(state, nav, tools, compact, bottomNav, narrow = width < Dimens.HeaderWide.value)
                            Scrim(state, Modifier.matchParentSize())
                        }
                    }
                    val consumed = when {
                        !visible -> WindowInsets(0, 0, 0, 0)
                        bottomNav -> insets.only(WindowInsetsSides.Vertical)
                        else -> insets.only(WindowInsetsSides.Top)
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(consumed)) { content() }
                    if (visible && bottomNav) {
                        Box(Modifier.fillMaxWidth().windowInsetsPadding(insets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
                            BottomNav(nav)
                            Scrim(state, Modifier.matchParentSize())
                        }
                    }
                }
            }
            ShellWindowHost(state, pageHaze, windowShown)
        }
    }
}

@Composable
private fun Scrim(state: ShellState, modifier: Modifier) {
    val dismiss = state.scrims.lastOrNull() ?: return
    Box(modifier.background(Color.Black.copy(alpha = 0.5f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { dismiss.value() })
}

@Composable
private fun HeaderBar(state: ShellState, nav: List<ShellNavItem>, tools: @Composable RowScope.() -> Unit, compact: Boolean, bottomNav: Boolean, narrow: Boolean) {
    Row(
        Modifier.fillMaxWidth().height(if (compact) Dimens.HeaderCompact else Dimens.Header)
            .padding(top = if (compact) 8.dp else Dimens.HeaderTop)
            .padding(horizontal = when { compact -> 8.dp; narrow -> Dimens.HeaderSideNarrow; else -> Dimens.HeaderSide }),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else if (narrow) 3.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The buttons stand closer together than the room Android keeps around each would let them.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            val back = state.backs.lastOrNull()
            val size = headerButtonSize()
            if (back != null) HeaderButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClick = { back.value() })
            else GamePortLogo(Modifier.size(size))
            if (!bottomNav) {
                Row(Modifier.padding(start = if (narrow) 3.dp else 10.dp).controlGlass(Shapes.Pill).padding(Dimens.PillAir), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    nav.forEach { NavPill(it, narrow) }
                }
            }
            Spacer(Modifier.weight(1f))
            state.leads.lastOrNull()?.let {
                it.value.invoke(this)
                Spacer(Modifier.width(if (compact) 1.dp else 3.dp))
            }
            tools()
        }
    }
}

@Composable
private fun NavPill(item: ShellNavItem, narrow: Boolean) {
    val content = if (item.selected) MaterialTheme.colorScheme.onPrimary else Color.White
    Row(
        item.modifier
            .height(Dimens.ControlSmall)
            .focusRing(Shapes.Pill)
            .clip(Shapes.Pill)
            .background(if (item.selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .clickable(role = Role.Tab, onClick = item.onClick)
            .padding(horizontal = if (narrow) 10.dp else 13.dp),
        horizontalArrangement = Arrangement.spacedBy(if (narrow) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(item.icon, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
        Text(item.label, color = content, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium, fontSize = if (narrow) 13.sp else 14.sp), maxLines = 1)
    }
}

@Composable
private fun BottomNav(nav: List<ShellNavItem>) {
    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp).fillMaxWidth().height(Dimens.BottomBar - 4.dp).controlGlass(Shapes.Pill).padding(5.dp)) {
        nav.forEach { item ->
            val content = if (item.selected) MaterialTheme.colorScheme.onPrimary else Color.White
            Column(
                item.modifier
                    .weight(1f)
                    .fillMaxSize()
                    .focusRing(Shapes.Pill)
                    .clip(Shapes.Pill)
                    .background(if (item.selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable(role = Role.Tab, onClick = item.onClick),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(item.icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
                Text(item.label, color = content, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

/** The buttons the page on screen put in the header; the shell's tools place them among their own. */
@Composable
fun RowScope.ShellPageActions() {
    val actions = LocalShellState.current?.actions?.lastOrNull() ?: return
    actions.value.invoke(this)
}

/** The help button of the page, when it has one. */
@Composable
fun ShellPageHelp(size: Dp) {
    val kind = LocalShellState.current?.helps?.lastOrNull()?.value ?: return
    TourHelpButton(kind, Modifier.size(size))
}

/** The number a page gave for the downloads button. */
@Composable
fun shellDownloads(): Int = LocalShellState.current?.downloads?.lastOrNull()?.value ?: 0
