package app.gameport.feature.game

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import app.gameport.core.designsystem.component.KeyChip
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.SwitchRow
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.designsystem.theme.infoGlass
import app.gameport.core.model.ControlRef
import app.gameport.core.model.ControllerMapping
import app.gameport.core.model.Hand

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ControllerCard(hand: Hand, mapping: ControllerMapping, onSelect: (ControlRef) -> Unit, modifier: Modifier) {
    val controls = mapping.detected.filter { it.hand == hand && it.group != "thumbrest" }.sortedBy { ORDER.indexOf(it.group).let { i -> if (i < 0) ORDER.size else i } }
    Column(modifier.glass(Shapes.Card).padding(horizontal = 17.dp, vertical = 14.dp)) {
        Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SportsEsports, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(stringResource(if (hand == Hand.LEFT) R.string.controllers_left else R.string.controllers_right), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        }
        if (controls.isEmpty()) Text(stringResource(R.string.controllers_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        controls.forEach { source ->
            Row(
                Modifier.fillMaxWidth().focusRing(Shapes.Row).clip(Shapes.Row).clickable { onSelect(source) }.heightIn(min = 48.dp).padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(controlLabel(source.group), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                val targets = mapping.targetsFor(source)
                FlowRow(Modifier.weight(1.4f), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (targets.isEmpty()) KeyChip(stringResource(R.string.controllers_nothing), empty = true)
                    targets.forEach { KeyChip(targetLabel(it)) }
                    // Adding a button: the same window, where more than one can be ticked.
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.controllers_add), modifier = Modifier.padding(start = 6.dp).size(20.dp))
                }
            }
        }
    }
}

/**
 * The switch that makes the game use Valve's plugin for the Steam Frame: its title, what it unlocks, and that a change patches the game again. The whole row is the switch (one target and
 * one name for a screen reader); it waits while the game is being patched.
 */
@Composable
internal fun FramePluginChoice(on: Boolean, enabled: Boolean, work: app.gameport.core.model.InstallState?, onChange: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    SwitchRow(
        stringResource(R.string.controllers_plugin_title),
        checked = on,
        onCheckedChange = onChange,
        text = stringResource(R.string.controllers_plugin_legend),
        enabled = enabled,
    )
    if (work != null) FramePluginProgress(work)
    }
}

/** What happens while the game is patched again, in words and with a bar: why the switch waits, and what is expected of the player when Android asks for something. */
@Composable
private fun FramePluginProgress(work: app.gameport.core.model.InstallState) {
    val installing = work as? app.gameport.core.model.InstallState.Installing
    val confirm = installing?.step == app.gameport.core.model.InstallStep.AWAITING_CONFIRMATION
    val fraction: Float? = when (work) {
        is app.gameport.core.model.InstallState.Downloading -> work.progress
        is app.gameport.core.model.InstallState.Installing -> if (work.step == app.gameport.core.model.InstallStep.COPYING) work.progress else null
        else -> null
    }
    val text = when {
        confirm -> R.string.controllers_plugin_busy_confirm
        work is app.gameport.core.model.InstallState.Patching -> R.string.controllers_plugin_busy_patching
        installing != null -> R.string.controllers_plugin_busy_installing
        else -> R.string.controllers_plugin_busy_other
    }
    Column(Modifier.fillMaxWidth().infoGlass(Shapes.Row).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
        if (confirm) Unit else if (fraction != null) androidx.compose.material3.LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        else androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

/**
 * What the game really binds on the table it is read through, when nothing of the Steam Frame's is translated (its own table for this device, or the Touch's): the profile it came
 * from and, for each hand, the controls it uses. Read only: the choice of the Steam Frame's controls, above, is what opens the mapping.
 */
@Composable
internal fun RealTableCard(mapping: ControllerMapping, canChoose: Boolean) {
    val byHand = remember(mapping.tableControls) {
        mapping.tableControls
            .sortedWith(compareBy({ it.hand.ordinal }, { ORDER.indexOf(it.group).let { i -> if (i < 0) ORDER.size else i } }, { it.group }))
            .groupBy { it.hand }
    }
    Column(
        Modifier.fillMaxWidth().glass(Shapes.Card).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.controllers_real_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.controllers_real_profile, mapping.table.removePrefix("/interaction_profiles/")),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        byHand.forEach { (hand, controls) ->
            Text(
                stringResource(
                    R.string.controllers_real_hand,
                    stringResource(if (hand == Hand.LEFT) R.string.controllers_left else R.string.controllers_right),
                    controls.map { controlLabel(it.group) }.joinToString(", "),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        // The way to the Steam Frame's controls is only mentioned when the menu that offers them is on the page.
        Text(stringResource(if (mapping.effective == app.gameport.core.model.PresentedControllers.FRAME) R.string.controllers_real_hint_fallback else if (mapping.used == "touch") R.string.controllers_real_hint_touch else if (canChoose) R.string.controllers_real_hint else R.string.controllers_real_hint_alone), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}
