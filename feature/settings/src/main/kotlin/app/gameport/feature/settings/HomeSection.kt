package app.gameport.feature.settings

import androidx.compose.material.icons.outlined.ViewSidebar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Vrpano
import androidx.compose.runtime.Composable
import app.gameport.core.model.ContinueScope
import app.gameport.core.model.DisplaySettings
import app.gameport.core.model.NewRailSize

/** What the home shows. */
@Composable
internal fun HomeSection(display: DisplaySettings, isHeadset: Boolean, hasPorts: Boolean, onChange: Change) {
    val defaults = DisplaySettings()
    Text(stringResource(R.string.settings_group_rows), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurfaceVariant)
    ResettableSwitch(R.string.settings_home_continue, R.string.settings_home_continue_description, display.showContinue, defaults.showContinue, Icons.Outlined.PlayArrow) { value -> onChange { it.copy(showContinue = value) } }
    // Only a device with VR has two tabs, so only there is there a choice to make.
    if (isHeadset && display.showContinue) {
        SizeSetting(
            R.string.settings_continue_scope, Icons.Outlined.Vrpano,
            listOf(R.string.settings_continue_scope_all, R.string.settings_continue_scope_tab),
            display.continueScope.ordinal, defaults.continueScope.ordinal, description = R.string.settings_continue_scope_description,
        ) { index -> onChange { it.copy(continueScope = ContinueScope.entries[index]) } }
    }
    ResettableSwitch(R.string.settings_home_favorites, R.string.settings_home_favorites_description, display.showFavorites, defaults.showFavorites, Icons.Outlined.FavoriteBorder) { value -> onChange { it.copy(showFavorites = value) } }
    if (hasPorts) ResettableSwitch(R.string.settings_home_ports, R.string.settings_home_ports_description, display.showPorts, defaults.showPorts, Icons.Outlined.Power) { value -> onChange { it.copy(showPorts = value) } }
    ResettableSwitch(R.string.settings_hide_uninstalled, R.string.settings_hide_uninstalled_description, display.hideUninstalled, defaults.hideUninstalled, Icons.Outlined.VisibilityOff) { value -> onChange { it.copy(hideUninstalled = value) } }
    ResettableSwitch(R.string.settings_home_new_side, R.string.settings_home_new_side_description, display.newOnSide, defaults.newOnSide, Icons.Outlined.ViewSidebar) { value -> onChange { it.copy(newOnSide = value) } }
    SizeSetting(
        R.string.settings_new_rail_size, Icons.Outlined.ViewCarousel,
        listOf(R.string.settings_new_rail_compact, R.string.settings_new_rail_medium, R.string.settings_new_rail_wide),
        display.newRailSize.ordinal, defaults.newRailSize.ordinal, description = R.string.settings_new_rail_size_description,
    ) { index -> onChange { it.copy(newRailSize = NewRailSize.entries[index]) } }

    ResetSection(R.string.settings_reset_home, R.string.settings_reset_home_message) { onChange { it.withDefaultHome() } }
}
