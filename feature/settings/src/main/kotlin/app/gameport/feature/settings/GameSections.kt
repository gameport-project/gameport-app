package app.gameport.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Deblur
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.GlassSlider
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.theme.SharpnessPink
import app.gameport.core.model.PlayerDefaults
import app.gameport.core.model.Sharpening
import app.gameport.core.model.Sharpness

@Composable
internal fun GamesSection(heightCm: Int, onHeightChanged: (Int) -> Unit) {
    val range = PlayerDefaults.HEIGHT_RANGE_CM
    SettingCard(
        stringResource(R.string.settings_games_height, heightCm), text = stringResource(R.string.settings_games_height_description), icon = Icons.Outlined.Person,
        controlWidth = 300.dp,
        control = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassSlider(heightCm, onHeightChanged, Modifier.width(228.dp), range.first..range.last)
                Text(stringResource(R.string.settings_cm, heightCm), Modifier.widthIn(min = 52.dp), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            }
        },
    )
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
    PlainSwitch(R.string.settings_free_memory, R.string.settings_free_memory_description, freeMemory, Icons.Outlined.Memory, onFreeMemoryChanged)
    if (Sharpening.offeredOn(platformId)) SharpnessDefault(defaults.sharpening, platformId, onSharpeningChosen)
    if (Sharpening.byGamePort(platformId) && defaults.sharpening != Sharpness.OFF) {
        SettingCard(stringResource(R.string.settings_sharpening_area), icon = Icons.Filled.Deblur, tint = SharpnessPink) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                val range = Sharpening.AREA_RANGE
                GlassSlider(defaults.sharpenArea, { onSharpenAreaChosen(Sharpening.area(it)) }, Modifier.weight(1f), range.first..range.last, SharpnessPink)
                Text(stringResource(R.string.settings_percent, defaults.sharpenArea), Modifier.widthIn(min = 52.dp), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** The default sharpening, for every game that made no choice of its own, among the levels this device offers. */
@Composable
private fun SharpnessDefault(chosen: Sharpness, platformId: String?, onChosen: (Sharpness) -> Unit) {
    val own = Sharpening.byGamePort(platformId)
    SegmentedSetting(
        R.string.settings_sharpening, Icons.Filled.Deblur, Sharpening.offered(platformId), Sharpening.shown(chosen, platformId),
        {
            stringResource(
                when (it) {
                    Sharpness.OFF -> R.string.settings_filter_off
                    Sharpness.LOW -> R.string.settings_sharpness_low
                    Sharpness.MEDIUM -> if (own) R.string.settings_sharpness_medium else R.string.settings_filter_on
                    Sharpness.HIGH -> R.string.settings_sharpness_high
                },
            )
        },
        onChosen, text = stringResource(if (own) R.string.settings_sharpening_description_centre else R.string.settings_sharpening_description),
        tint = SharpnessPink,
    )
}
