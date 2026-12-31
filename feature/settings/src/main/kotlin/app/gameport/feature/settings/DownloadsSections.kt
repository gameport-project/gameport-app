package app.gameport.feature.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.AdaptiveSettingRow
import app.gameport.core.designsystem.component.ChoiceRow
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.ScrollDropdown
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.AppLanguage
import app.gameport.core.model.SpeedUnit
import app.gameport.core.model.SteamRegions

@Composable
internal fun DownloadsSection(speedUnit: SpeedUnit, onSelect: (SpeedUnit) -> Unit, regionId: Int, onRegionSelected: (Int) -> Unit, downloadsAtOnce: Int, onDownloadsAtOnceChanged: (Int) -> Unit) {
    SettingCard(stringResource(R.string.settings_speed_unit)) {
        SpeedUnit.entries.forEach { unit ->
            ChoiceRow(
                stringResource(if (unit == SpeedUnit.MEGABYTES_PER_SECOND) R.string.settings_unit_megabytes else R.string.settings_unit_megabits),
                unit == speedUnit, { onSelect(unit) }, Modifier.focusRing(Shapes.Pill),
            )
        }
    }
    // The region downloads come from.
    AdaptiveSettingRow(stringResource(R.string.settings_download_region), text = stringResource(R.string.settings_download_region_description)) {
        ScrollDropdown(
            listOf(SteamRegions.AUTOMATIC) + SteamRegions.all.map { (id, _) -> id }, regionId,
            { id -> SteamRegions.nameOf(id) ?: stringResource(R.string.settings_download_region_auto) }, onRegionSelected,
        )
    }
    // How many games download at once, from 1 to 10; the installs that follow always go one after the other.
    AdaptiveSettingRow(stringResource(R.string.settings_downloads_at_once), text = stringResource(R.string.settings_downloads_at_once_description)) {
        ScrollDropdown((1..10).toList(), downloadsAtOnce, { it.toString() }, onDownloadsAtOnceChanged)
    }
}

@Composable
internal fun LanguageSection(selected: AppLanguage, onSelect: (AppLanguage) -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        SectionText(stringResource(R.string.settings_language_description))
        AppLanguage.entries.forEach { language ->
            // Each language is written in itself, so it stays findable whatever language is shown now.
            ChoiceRow(
                language.nativeName ?: stringResource(R.string.settings_language_auto), language == selected,
                { if (language != selected) onSelect(language) }, Modifier.focusRing(Shapes.Pill),
            )
        }
    }
}
