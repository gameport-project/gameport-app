package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.CollapsibleCard
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.NoticeBlock
import app.gameport.core.designsystem.component.NoticeLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.layout.PageColumn
import app.gameport.core.designsystem.component.MarkTile
import app.gameport.core.designsystem.layout.SubPage
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.model.ControlRef
import app.gameport.core.model.ControllerMapping
import app.gameport.core.model.ControllerPreset
import app.gameport.core.model.Hand
import app.gameport.core.model.SavedControllerProfile

/**
 * Lets the player choose, for one game, where each control of the Steam Frame's controllers goes on
 * the controllers of this device. Off by default: GamePort's own mapping applies until it is switched on.
 */
@Composable
fun ControllersScreen(onBack: () -> Unit, viewModel: ControllersViewModel = hiltViewModel()) {
    val mapping by viewModel.mapping.collectAsStateWithLifecycle()
    val gameName by viewModel.gameName.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val answer by viewModel.myAnswer.collectAsStateWithLifecycle()
    val community by viewModel.community.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val framePlugin by viewModel.framePlugin.collectAsStateWithLifecycle()
    val framePluginOn by viewModel.framePluginOn.collectAsStateWithLifecycle()
    val framePluginBusy by viewModel.framePluginBusy.collectAsStateWithLifecycle()
    val framePluginWork by viewModel.framePluginWork.collectAsStateWithLifecycle()
    ControllersContent(
        mapping, gameName, onBack, viewModel::onChoose, viewModel::onReset, viewModel.deviceFamily,
        canUndo = history.canUndo, canRedo = history.canRedo, onUndo = viewModel::onUndo, onRedo = viewModel::onRedo,
        onPreset = viewModel::onPreset,
        onPresented = viewModel::onPresented,
        profiles = profiles,
        onSaveProfile = viewModel::onSaveProfile,
        onApplyProfile = viewModel::onApplyProfile,
        onDeleteProfile = viewModel::onDeleteProfile,
        feedback = ControllerFeedbackPage(answer, viewModel::onAnswer, community),
        framePlugin = framePlugin,
        framePluginOn = framePluginOn,
        framePluginBusy = framePluginBusy,
        framePluginWork = framePluginWork,
        onFramePlugin = viewModel::onFramePluginChosen,
    )
}

/** The page of the controllers, from what it shows: the screen feeds it from the game, the tour of the page feeds it made-up values. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ControllersContent(
    mapping: ControllerMapping,
    gameName: String,
    onBack: () -> Unit,
    onChoose: (Map<ControlRef, List<ControlRef>>) -> Unit,
    onReset: () -> Unit,
    deviceFamily: String? = null,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    /** A ready-made preset chosen from the menu, or automatic when null. */
    onPreset: (ControllerPreset?) -> Unit = {},
    /** The table of the game put forward (its Steam Frame's or its Quest's, or automatic), chosen from the menu shown when the game has more than one. */
    onPresented: (app.gameport.core.model.PresentedControllers) -> Unit = {},
    /** The profiles saved for the game, and what the page does with them: keep the mapping as it is now under a name, go back to one, delete one. */
    profiles: List<SavedControllerProfile> = emptyList(),
    onSaveProfile: (String) -> Unit = {},
    onApplyProfile: (SavedControllerProfile) -> Unit = {},
    onDeleteProfile: (String) -> Unit = {},
    /** The player's answer about the controls and the mappings players say work; null where there is nothing to say (the tour of the page). */
    feedback: ControllerFeedbackPage? = null,
    /** Whether the game carries Valve's Unreal plugin for the Steam Frame, and whether its extensions are offered; and what the page does when the player changes that. */
    framePlugin: app.gameport.core.model.SteamFramePluginState = app.gameport.core.model.SteamFramePluginState.NONE,
    /** What the switch shows: the player's choice, at once (the marks in the game only change when it has been patched again). Disabled while [framePluginBusy]. */
    framePluginOn: Boolean = true,
    framePluginBusy: Boolean = false,
    framePluginWork: app.gameport.core.model.InstallState? = null,
    onFramePlugin: (Boolean) -> Unit = {},
) {
    var confirmingReset by remember { mutableStateOf(false) }
    // The window that asks for the name of a profile, while a mapping is being saved.
    var namingProfile by remember { mutableStateOf(false) }
    // The Steam Frame (or Meta) control being remapped, while the player picks where it goes.
    var capturing by remember { mutableStateOf<ControlRef?>(null) }
    // The control selected on the drawing or in the list: its destination stands out on the device's controller.
    var focused by remember { mutableStateOf<ControlRef?>(null) }
    // A touch on the drawing only selects a control (its destination lights up); the window to choose it opens from the panel under the drawing.
    val select: (ControlRef?) -> Unit = { source -> focused = source }
    // A touch on a row of the list selects it and, when the mapping can be customised, opens the window at once.
    val selectFromList: (ControlRef) -> Unit = { source -> focused = source; capturing = source }
    var showList by remember { mutableStateOf(false) }
    // Which controller is on the left of the drawing: the one of this device (where the player's own buttons are) unless the player swaps them.
    var deviceFirst by rememberSaveable { mutableStateOf(true) }
    // A link that would sit next to existing ones waits for the player to say whether it replaces them or comes in addition.
    var conflict by remember { mutableStateOf<LinkConflict?>(null) }
    val requestLink: (ControlRef, ControlRef) -> Unit = { source, target ->
        val allocation = mapping.allocation()
        val goesTo = allocation[source].orEmpty()
        val triggers = allocation.filter { (other, targets) -> other != source && target in targets }.keys.toList()
        when {
            // The link exists: touching it again takes it away (and undo brings it back).
            target in goesTo -> onChoose(mapOf(source to goesTo - target))
            goesTo.isEmpty() && triggers.isEmpty() -> onChoose(mapOf(source to listOf(target)))
            else -> conflict = LinkConflict(source, target, goesTo, triggers)
        }
    }

    conflict?.let { c ->
        val allocation = mapping.allocation()
        MappingConflictDialog(
            onAdd = { conflict = null; onChoose(mapOf(c.source to c.goesTo + c.target)) },
            onReplace = {
                conflict = null
                // Replacing: the control goes only here, and the others no longer trigger this button.
                val changes = LinkedHashMap<ControlRef, List<ControlRef>>()
                changes[c.source] = listOf(c.target)
                for (other in c.triggers) changes[other] = allocation[other].orEmpty() - c.target
                onChoose(changes)
            },
            onDismiss = { conflict = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (c.goesTo.isNotEmpty()) Text(stringResource(R.string.controllers_conflict_goes, targetLabel(c.source), c.goesTo.map { targetLabel(it) }.joinToString(", ")))
                if (c.triggers.isNotEmpty()) Text(stringResource(R.string.controllers_conflict_triggers, targetLabel(c.target), c.triggers.map { targetLabel(it) }.joinToString(", ")))
                Text(stringResource(R.string.controllers_conflict_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    if (namingProfile) ProfileNameDialog(profiles.size, onSave = { namingProfile = false; onSaveProfile(it) }, onDismiss = { namingProfile = false })

    if (confirmingReset) {
        ConfirmDialog(
            title = stringResource(R.string.controllers_reset_title),
            text = stringResource(R.string.controllers_reset_message),
            confirmLabel = stringResource(R.string.controllers_reset_confirm),
            confirmIcon = Icons.Filled.RestartAlt,
            dismissLabel = stringResource(R.string.game_settings_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = { confirmingReset = false; onReset() },
            onDismiss = { confirmingReset = false },
            danger = true,
        )
    }

    capturing?.let { source ->
        CaptureDialog(source, mapping.targetsFor(source), onApply = { onChoose(mapOf(source to it)); capturing = null }, onDismiss = { capturing = null })
    }

    SubPage(
        stringResource(R.string.controllers_title),
        gameName,
        onBack,
        mark = { MarkTile(Icons.Filled.SportsEsports, tint = KindBlue) },
        tour = app.gameport.core.model.TourKind.GAME_CONTROLLERS,
    ) {
        PageColumn {
                val tables = ControllerChoiceState.of(mapping, deviceFamily)
                // What the page says about the game and its controls, in one block, a line for each.
                NoticeBlock(controllerNotices(mapping, tables))
                // When the game has more than one table of controls (its Steam Frame's, its Quest's), which one is read can be chosen here, next to the presets. It is shown whatever the
                // table in use, so a choice can always be taken back.
                if (tables.choosable && tables.offered.size > 1) TableChoice(tables.offered, mapping.presented, tables.usedTable, mapping.addedFrameControls, framePlugin == app.gameport.core.model.SteamFramePluginState.OFFERED && framePluginOn, onPresented)
                // A game that carries Valve's plugin for the Steam Frame, on any headset: the choice to use the plugin, which is what makes the game expose the
                // Frame's d-pad. Shown whichever controls are chosen, because the Automatic ones borrow the d-pad from the same table. Nothing for any other game or device.
                if (framePlugin.carriesPlugin) {
                    FramePluginChoice(framePluginOn, !framePluginBusy, framePluginWork, onFramePlugin)
                }
                if (mapping.showsRealTable) RealTableCard(mapping, canChoose = tables.choosable && tables.offered.size > 1)
                // Nothing to remap while GamePort puts nothing on the controllers, nor when the Steam Frame's were asked for and the game was given its own table (the card says so).
                if (mapping.translated && !mapping.showsRealTable) {
                    Text(
                        stringResource(R.string.controllers_explanation),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.widthIn(max = 720.dp),
                    )

                    Column(Modifier.fillMaxWidth().tourTarget(TourIds.CONTROLLERS_CARDS), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        // What the game uses on the Steam Frame's controllers, above the mapping choices, folded until opened.
                        GameTableCompact(mapping)
                        // The presets, the profiles, undo and redo for every choice, and the side each controller is drawn on.
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                            PresetMenu(mapping, onAutomaticChosen = { confirmingReset = true }, onPreset = onPreset)
                            ProfilesMenu(mapping, profiles, onSaveAsked = { namingProfile = true }, onApply = onApplyProfile, onDelete = onDeleteProfile)
                            CircleButton(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.controllers_undo), onUndo, enabled = canUndo)
                            CircleButton(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.controllers_redo), onRedo, enabled = canRedo)
                            PillButton(stringResource(R.string.controllers_swap), Icons.Filled.SwapHoriz, { deviceFirst = !deviceFirst })
                            PillButton(
                                stringResource(R.string.controllers_reset),
                                Icons.Filled.RestartAlt,
                                { confirmingReset = true },
                                Modifier.tourTarget(TourIds.CONTROLLERS_RESET),
                                kind = ButtonKind.DESTRUCTIVE,
                                enabled = mapping.overrides.isNotEmpty(),
                            )
                        }
                        ControllerStage(mapping, deviceFamily, focused, select, onToggleTarget = requestLink, deviceFirst = deviceFirst)
                        // The list stays available, folded in a card like the one of the keys the game uses: the same choices, for a screen reader or a finger that misses a small control.
                        CollapsibleCard(stringResource(R.string.controllers_list_show), showList, { showList = !showList }, icon = Icons.AutoMirrored.Filled.List) {
                                BoxWithConstraints(Modifier.fillMaxWidth()) {
                                    val wide = maxWidth >= 640.dp
                                    val cards: @Composable (Modifier) -> Unit = { modifier ->
                                        ControllerCard(Hand.LEFT, mapping, selectFromList, modifier)
                                        ControllerCard(Hand.RIGHT, mapping, selectFromList, modifier)
                                    }
                                    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { cards(Modifier.weight(1f)) }
                                    else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { cards(Modifier.fillMaxWidth()) }
                                }
                        }
                    }

                    if (feedback != null) ControllerFeedbackSections(mapping, feedback, onChoose)
                }
        }
    }
}

/** What the page says about the game and its controls: where they come from, what is added, what waits for the next start, and what is done by itself. */
@Composable
private fun controllerNotices(mapping: ControllerMapping, tables: ControllerChoiceState): List<NoticeLine> = buildList {
    // Only when GamePort matches the Steam Frame's controls to this device: the games were made for it, some name its controllers alone and others go beyond.
    if (mapping.translated) add(NoticeLine(stringResource(R.string.controllers_origin_note), dot = KindBlue))
    // A game made for the Steam Frame may use controls (X and Y of the right hand, the d-pad) that its Quest controls do not bind: GamePort then adds them, and says it, and what can be
    // done if they still do nothing. Said only when it really added some: a game read through its own Quest controls (Moss II, with its own X and Y) gets no such message.
    if (tables.choosable && tables.offered.size > 1 && mapping.effective != app.gameport.core.model.PresentedControllers.FRAME && mapping.addedFrameControls) {
        add(NoticeLine(stringResource(R.string.controllers_xy_hint)))
    }
    // With the Quest's controls chosen nothing of the Steam Frame's appears on the page: the game's own table is shown once it has run with them, and until then a line says what
    // will happen at the next start.
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when {
        mapping.showsRealTable -> Unit
        // The choice was tried and could not be followed: said, instead of what would happen at the next start.
        mapping.presented != app.gameport.core.model.PresentedControllers.AUTO && (tables.fallback || tables.ignored) -> add(NoticeLine(stringResource(R.string.controllers_choice_failed), dot = muted))
        // Automatic was just chosen: what the last start reported belongs to the choice it was made with.
        mapping.autoAwaitsLaunch -> add(NoticeLine(stringResource(R.string.controllers_auto_waiting)))
        mapping.effective == app.gameport.core.model.PresentedControllers.TOUCH -> add(NoticeLine(stringResource(R.string.controllers_touch_next), dot = muted))
        // The game has not told yet what it reads (never started, or started with a patch that does not say). Said whatever is shown below, so that a page that cannot say
        // which tables the game has says why.
        tables.waitingForLaunch || (!mapping.translated && (mapping.used == "native" || mapping.used == "touch") && mapping.tableControls.isEmpty()) ->
            add(NoticeLine(stringResource(R.string.controllers_real_waiting)))
    }
    // Only what GamePort does by itself is told here; forcing the Steam Frame's controls adds no message. Not when the developer's list is what puts them there: the game may
    // well have controls for this device.
    if (mapping.automatic && mapping.listed == app.gameport.core.model.PresentedControllers.AUTO) {
        add(NoticeLine(stringResource(R.string.controllers_status_automatic), dot = MaterialTheme.colorScheme.primary))
    }
}

/** A link the player asked for that would sit next to existing ones: [goesTo] are where its control already goes, [triggers] the controls its button already triggers. */
private data class LinkConflict(val source: ControlRef, val target: ControlRef, val goesTo: List<ControlRef>, val triggers: List<ControlRef>)
