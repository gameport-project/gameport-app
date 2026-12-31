package app.gameport.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Deblur
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.PercentSlider
import app.gameport.core.designsystem.component.PillTabs
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.theme.SharpnessPink
import app.gameport.core.model.PlayerDefaults
import app.gameport.core.model.Sharpening
import app.gameport.core.model.Sharpness

@Composable
internal fun GamesSection(heightCm: Int, onHeightChanged: (Int) -> Unit) {
    SectionText(stringResource(R.string.settings_games_description))
    SettingCard(stringResource(R.string.settings_games_height, heightCm), text = stringResource(R.string.settings_games_height_description)) {
        Slider(
            value = heightCm.toFloat(),
            onValueChange = { onHeightChanged(it.toInt()) },
            valueRange = PlayerDefaults.HEIGHT_RANGE_CM.first.toFloat()..PlayerDefaults.HEIGHT_RANGE_CM.last.toFloat(),
        )
    }
}

@Composable
internal fun PerformanceSection(
    freeMemory: Boolean,
    onFreeMemoryChanged: (Boolean) -> Unit,
    defaults: PlayerDefaults,
    platformId: String?,
    onSharpeningChosen: (Sharpness) -> Unit,
    onSharpenAreaChosen: (Int) -> Unit,
) {
    SectionText(stringResource(R.string.settings_performance_description))
    PlainSwitch(R.string.settings_free_memory, R.string.settings_free_memory_description, freeMemory, onFreeMemoryChanged)
    if (Sharpening.offeredOn(platformId)) SharpnessDefault(defaults.sharpening, platformId, onSharpeningChosen)
    if (Sharpening.byGamePort(platformId) && defaults.sharpening != Sharpness.OFF) {
        GlassCard {
            PercentSlider(
                title = stringResource(R.string.settings_sharpening_area),
                percent = defaults.sharpenArea,
                range = Sharpening.AREA_RANGE,
                onChosen = { onSharpenAreaChosen(Sharpening.area(it)) },
                color = SharpnessPink,
            )
        }
    }
}

/** The default sharpening, for every game that made no choice of its own, among the levels this device offers. */
@Composable
private fun SharpnessDefault(chosen: Sharpness, platformId: String?, onChosen: (Sharpness) -> Unit) {
    val own = Sharpening.byGamePort(platformId)
    val levels = Sharpening.offered(platformId)
    SettingCard(
        stringResource(R.string.settings_sharpening),
        text = stringResource(if (own) R.string.settings_sharpening_description_centre else R.string.settings_sharpening_description),
        icon = Icons.Filled.Deblur, tint = SharpnessPink,
    ) {
        PillTabs(
            labels = levels.map {
                stringResource(
                    when (it) {
                        Sharpness.OFF -> R.string.settings_filter_off
                        Sharpness.LOW -> R.string.settings_sharpness_low
                        Sharpness.MEDIUM -> if (own) R.string.settings_sharpness_medium else R.string.settings_filter_on
                        Sharpness.HIGH -> R.string.settings_sharpness_high
                    },
                )
            },
            selectedIndex = levels.indexOf(Sharpening.shown(chosen, platformId)),
            onSelect = { onChosen(levels[it]) },
            modifier = Modifier,
            fitLabels = true,
        )
    }
}
