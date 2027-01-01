package app.gameport.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GlassDropdown
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.model.AppLanguage
import app.gameport.core.model.SpeedUnit
import app.gameport.core.model.SteamRegions

@Composable
internal fun DownloadsSection(speedUnit: SpeedUnit, onSelect: (SpeedUnit) -> Unit, regionId: Int, onRegionSelected: (Int) -> Unit, downloadsAtOnce: Int, onDownloadsAtOnceChanged: (Int) -> Unit) {
    SegmentedSetting(
        R.string.settings_speed_unit, Icons.Outlined.Speed, SpeedUnit.entries.toList(), speedUnit,
        { stringResource(if (it == SpeedUnit.MEGABYTES_PER_SECOND) R.string.settings_unit_megabytes_short else R.string.settings_unit_megabits_short) }, onSelect,
        text = stringResource(R.string.settings_unit_megabytes) + ", " + stringResource(R.string.settings_unit_megabits) + ".",
    )
    // How many games download at once, from 1 to 10; the installs that follow always go one after the other.
    SegmentedSetting(
        R.string.settings_downloads_at_once, Icons.Outlined.FileDownload, (1..10).toList(), downloadsAtOnce, { it.toString() }, onDownloadsAtOnceChanged,
        text = stringResource(R.string.settings_downloads_at_once_description),
    )
    // The region downloads come from: there are too many for a row of buttons.
    SettingCard(
        stringResource(R.string.settings_download_region), text = stringResource(R.string.settings_download_region_description), icon = Icons.Outlined.Language,
        controlWidth = 240.dp,
        control = {
            GlassDropdown(
                listOf(SteamRegions.AUTOMATIC) + SteamRegions.all.map { (id, _) -> id }, regionId,
                { id -> SteamRegions.nameOf(id) ?: stringResource(R.string.settings_download_region_auto) }, onRegionSelected,
            )
        },
    )
}

@Composable
internal fun LanguageSection(selected: AppLanguage, onSelect: (AppLanguage) -> Unit) {
    // Each language is written in itself, so it stays findable whatever language is shown now.
    val automatic = stringResource(R.string.settings_language_auto)
    SegmentedSetting(
        R.string.settings_language_title, Icons.Outlined.Language, AppLanguage.entries.toList(), selected,
        { it.nativeName ?: automatic }, { if (it != selected) onSelect(it) }, text = stringResource(R.string.settings_language_description),
    )
}
