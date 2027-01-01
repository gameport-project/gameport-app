package app.gameport.feature.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Panorama
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.model.CoverSize
import app.gameport.core.model.CoverSpacing
import app.gameport.core.model.DisplaySettings
import app.gameport.core.model.HoverAnimation
import app.gameport.core.model.PillSize

/** How the app looks: the look itself, then the artwork behind the pages, the covers and the page of a game. A changed value has a button that puts it back to the default. */
@Composable
internal fun AppearanceSection(display: DisplaySettings, onChange: Change) {
    val defaults = DisplaySettings()
    GlassCard(Modifier.fillMaxWidth()) { LookControls(display, onChange, Modifier.widthIn(max = LOOK_WIDTH), explain = true) }

    GroupLabel(R.string.settings_group_library_background)
    ResettableSwitch(R.string.settings_backdrop_switch, R.string.settings_backdrop_switch_description, display.backdrop, defaults.backdrop, Icons.Outlined.Image) { on -> onChange { it.copy(backdrop = on) } }
    // How clear the artwork is, where it is what stands behind the pages.
    if (display.backdrop) {
        SliderSetting(
            R.string.settings_backdrop_strength, Icons.Outlined.Tune, display.backdropStrength,
            stringResource(R.string.settings_backdrop_strength_description), stringResource(R.string.settings_percent, display.backdropStrength),
            { value -> onChange { it.copy(backdropStrength = value) } },
            onReset = if (display.backdropStrength == defaults.backdropStrength) null else ({ onChange { it.copy(backdropStrength = defaults.backdropStrength) } }),
        )
    }

    GroupLabel(R.string.settings_group_covers)
    ResettableSwitch(R.string.settings_cover_titles, R.string.settings_cover_titles_description, display.coverTitles, defaults.coverTitles, Icons.Outlined.TextFields) { value -> onChange { it.copy(coverTitles = value) } }
    SizeSetting(
        R.string.settings_cover_size, Icons.Outlined.GridView,
        listOf(R.string.settings_size_mini, R.string.settings_size_small, R.string.settings_size_medium, R.string.settings_size_large),
        display.coverSize.ordinal, defaults.coverSize.ordinal,
    ) { index -> onChange { it.copy(coverSize = CoverSize.entries[index]) } }
    SizeSetting(
        R.string.settings_cover_spacing, Icons.Outlined.ZoomOutMap,
        listOf(R.string.settings_spacing_compact, R.string.settings_spacing_tight, R.string.settings_spacing_normal, R.string.settings_spacing_airy),
        display.coverSpacing.ordinal, defaults.coverSpacing.ordinal,
    ) { index -> onChange { it.copy(coverSpacing = CoverSpacing.entries[index]) } }
    SizeSetting(
        R.string.settings_hover, Icons.Outlined.Animation,
        listOf(R.string.settings_hover_full, R.string.settings_hover_reduced, R.string.settings_hover_none),
        display.hoverAnimation.ordinal, defaults.hoverAnimation.ordinal, description = R.string.settings_hover_description,
    ) { index -> onChange { it.copy(hoverAnimation = HoverAnimation.entries[index]) } }
    ResettableSwitch(R.string.settings_hero_title, R.string.settings_hero_title_description, display.heroBanner, defaults.heroBanner, Icons.Outlined.Label) { value -> onChange { it.copy(heroBanner = value) } }
    if (display.heroBanner) {
        SizeSetting(
            R.string.settings_pill_size, Icons.Outlined.Label,
            listOf(R.string.settings_size_small, R.string.settings_size_medium, R.string.settings_size_large),
            display.pillSize.ordinal, defaults.pillSize.ordinal, description = R.string.settings_pill_size_description,
        ) { index -> onChange { it.copy(pillSize = PillSize.entries[index]) } }
    }

    GroupLabel(R.string.settings_group_game_page)
    SliderSetting(
        R.string.settings_game_artwork, Icons.Outlined.Panorama, display.gameArtworkHeight,
        stringResource(R.string.settings_game_artwork_description), stringResource(R.string.settings_percent, display.gameArtworkHeight),
        { value -> onChange { it.copy(gameArtworkHeight = value) } },
        onReset = if (display.gameArtworkHeight == defaults.gameArtworkHeight) null else ({ onChange { it.copy(gameArtworkHeight = defaults.gameArtworkHeight) } }),
    )

    ResetSection(R.string.settings_reset_appearance, R.string.settings_reset_appearance_message) { onChange { it.withDefaultAppearance() } }
}

private val LOOK_WIDTH = 520.dp
