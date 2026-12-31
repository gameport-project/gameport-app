package app.gameport.feature.game

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Masks
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.ChoiceCard
import app.gameport.core.designsystem.layout.PageColumn
import app.gameport.core.designsystem.component.MarkTile
import app.gameport.core.designsystem.layout.SubPage
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.model.PassthroughMode
import app.gameport.core.model.RecenterMode

@Composable
fun GameCompatScreen(onBack: () -> Unit, viewModel: GameCompatViewModel = hiltViewModel()) {
    val mapping by viewModel.mapping.collectAsStateWithLifecycle()
    val settings by viewModel.gameSettings.collectAsStateWithLifecycle()
    val stageFallback by viewModel.stageFallback.collectAsStateWithLifecycle()
    val gameName by viewModel.gameName.collectAsStateWithLifecycle()
    val showOpenInVr by viewModel.showOpenInVr.collectAsStateWithLifecycle()
    val ovrPluginStandInHeld by viewModel.ovrPluginStandInHeld.collectAsStateWithLifecycle()
    val disguise by viewModel.disguise.collectAsStateWithLifecycle()
    val renameNeeded by viewModel.renameNeeded.collectAsStateWithLifecycle()
    val showHandTilt by viewModel.showHandTilt.collectAsStateWithLifecycle()
    val officialClientOn by viewModel.officialClientOn.collectAsStateWithLifecycle()
    val officialClientState by viewModel.officialClientState.collectAsStateWithLifecycle()
    val officialClientFits by viewModel.officialClientFits.collectAsStateWithLifecycle()
    val officialClientPaused by viewModel.officialClientPaused.collectAsStateWithLifecycle()
    val officialClientOtherAccount by viewModel.officialClientOtherAccount.collectAsStateWithLifecycle()
    val officialClientSetAside by viewModel.officialClientSetAside.collectAsStateWithLifecycle()
    GameCompatContent(mapping, settings, stageFallback, gameName, onBack, viewModel::onUseFrameChanged, viewModel::onRecenterChosen, showOpenInVr, viewModel::onOpenInVrChosen, viewModel.showOvrPluginStandIn, viewModel::onOvrPluginStandInChosen, viewModel::onPassthroughChosen, viewModel.passthroughListed, viewModel.showEyeFoveation, viewModel::onEyeFoveationChosen, viewModel.showHaptics, viewModel::onHapticsChosen, viewModel::onPackageNameChosen, viewModel.refusesReSignedGames, renameNeeded, viewModel.controllerDeviceFamily, showPicoDisguise = viewModel.showPicoDisguise, disguise = disguise, savesAsk = SavesAsk(viewModel.savesQuestion.collectAsStateWithLifecycle().value, viewModel::onSavesGoOn, viewModel::onSavesAskAgain, viewModel::onSavesLeave), onKeptCopyLook = (viewModel::onKeptCopyLook).takeIf { viewModel.keptCopy.collectAsStateWithLifecycle().value }, onPicoDisguiseChosen = viewModel::onPicoDisguiseChosen, onAllFilesAccessChosen = viewModel::onAllFilesAccessChosen,
        showHandTilt = showHandTilt, onHandTiltChosen = viewModel::onHandTiltChosen, onLanguageChosen = viewModel::onLanguageChosen,
        onWorkaroundChosen = viewModel::onWorkaroundChosen, workarounds = viewModel.workarounds.collectAsStateWithLifecycle().value, ovrPluginStandInHeld = ovrPluginStandInHeld,
        officialClientOn = officialClientOn, officialClientState = officialClientState, officialClientOtherAccount = officialClientOtherAccount, officialClientSetAside = officialClientSetAside, officialClientPaused = officialClientPaused, officialClientFits = officialClientFits, onOfficialClientChosen = viewModel::onOfficialClientChosen)
}

/** The page of the options, from what it shows: the screen feeds it from the game, the tour of the page feeds it made-up values. */
@Composable
internal fun GameCompatContent(
    mapping: app.gameport.core.model.ControllerMapping,
    settings: app.gameport.core.model.GameSettings,
    stageFallback: Boolean,
    gameName: String,
    onBack: () -> Unit,
    onUseFrameChanged: (Boolean) -> Unit,
    onRecenterChosen: (RecenterMode) -> Unit,
    showOpenInVr: Boolean = false,
    onOpenInVrChosen: (Boolean) -> Unit = {},
    showOvrPluginStandIn: Boolean = false,
    onOvrPluginStandInChosen: (app.gameport.core.model.WorkaroundMode) -> Unit = {},
    onPassthroughChosen: (PassthroughMode) -> Unit = {},
    passthroughListed: Boolean = false,
    showEyeFoveation: Boolean = false,
    onEyeFoveationChosen: (app.gameport.core.model.EyeFoveationMode) -> Unit = {},
    showHaptics: Boolean = false,
    onHapticsChosen: (Int) -> Unit = {},
    onPackageNameChosen: (app.gameport.core.model.PackageNameMode) -> Unit = {},
    refusesReSignedGames: Boolean = false,
    renameNeeded: Boolean = false,
    deviceFamily: String? = null,
    showPicoDisguise: Boolean = false,
    savesAsk: SavesAsk = SavesAsk(), onKeptCopyLook: (() -> Unit)? = null, disguise: app.gameport.core.model.DisguiseState = app.gameport.core.model.DisguiseState(),
    onPicoDisguiseChosen: (Boolean) -> Unit = {},
    onAllFilesAccessChosen: (Boolean) -> Unit = {},
    showHandTilt: Boolean = false,
    onHandTiltChosen: (app.gameport.core.model.HandTilt) -> Unit = {},
    onLanguageChosen: (String) -> Unit = {},
    onWorkaroundChosen: (String, app.gameport.core.model.WorkaroundMode) -> Unit = { _, _ -> },
    workarounds: List<WorkaroundRow> = emptyList(),
    ovrPluginStandInHeld: Boolean = false,
    officialClientOn: Boolean = true,
    officialClientState: app.gameport.core.install.OfficialClientFiles.State = app.gameport.core.install.OfficialClientFiles.State.NONE,
    officialClientOtherAccount: Boolean = false,
    officialClientSetAside: Boolean = false,
    officialClientPaused: Boolean = false,
    officialClientFits: Boolean = true,
    onOfficialClientChosen: (Boolean) -> Unit = {},
) {
    val choice = ControllerChoiceState.of(mapping, deviceFamily)
    SubPage(
        stringResource(R.string.gamecompat_title),
        gameName,
        onBack,
        mark = { MarkTile(Icons.Filled.Build, tint = KindBlue) },
        tour = app.gameport.core.model.TourKind.GAME_COMPAT,
    ) {
        PageColumn {
                // A change of name that was stopped: said where the choice was made.
                SavesQuestionCard(savesAsk)
                if (onKeptCopyLook != null && savesAsk.question == null) KeptCopyCard(onKeptCopyLook)
                ChoiceCard(
                    modifier = Modifier.tourTarget(TourIds.GAMECOMPAT_RECENTER),
                    title = stringResource(R.string.gamecompat_recenter),
                    icon = Icons.Filled.Refresh,
                    text = stringResource(R.string.gamecompat_recenter_legend),
                    labels = listOf(R.string.gamecompat_mode_auto, R.string.gamecompat_mode_on, R.string.gamecompat_mode_off).map { stringResource(it) },
                    selected = settings.recenter.ordinal,
                    onSelect = { onRecenterChosen(RecenterMode.entries[it]) },
                    // What GamePort did by itself, said only when it did.
                    note = stringResource(R.string.gamecompat_recenter_auto).takeIf { stageFallback && settings.recenter == RecenterMode.AUTO },
                )
                ChoiceCard(
                    title = stringResource(R.string.gamecompat_passthrough),
                    icon = Icons.Filled.Visibility,
                    text = stringResource(R.string.gamecompat_passthrough_legend),
                    labels = listOf(R.string.gamecompat_mode_auto, R.string.gamecompat_mode_on, R.string.gamecompat_mode_off).map { stringResource(it) },
                    selected = settings.passthrough.ordinal,
                    onSelect = { onPassthroughChosen(PassthroughMode.entries[it]) },
                    note = stringResource(R.string.gamecompat_passthrough_auto).takeIf { passthroughListed && settings.passthrough == PassthroughMode.AUTO },
                )
                ChoiceCard(
                    title = stringResource(R.string.gamecompat_package_name),
                    icon = Icons.Filled.Badge,
                    text = stringResource(R.string.gamecompat_package_name_legend),
                    labels = listOf(R.string.gamecompat_mode_auto, R.string.gamecompat_mode_on, R.string.gamecompat_mode_off).map { stringResource(it) },
                    selected = settings.packageName.ordinal,
                    onSelect = { onPackageNameChosen(app.gameport.core.model.PackageNameMode.entries[it]) },
                    note = stringResource(R.string.gamecompat_package_name_auto).takeIf { refusesReSignedGames && settings.packageName == app.gameport.core.model.PackageNameMode.AUTO },
                    warning = when {
                        refusesReSignedGames && settings.packageName == app.gameport.core.model.PackageNameMode.OFF -> stringResource(R.string.gamecompat_package_name_refused)
                        renameNeeded -> stringResource(R.string.gamecompat_package_name_warning)
                        else -> null
                    },
                )
                if (showEyeFoveation) ChoiceCard(
                    title = stringResource(R.string.gamecompat_eye_foveation),
                    icon = Icons.Filled.CenterFocusStrong,
                    text = stringResource(R.string.gamecompat_eye_foveation_legend),
                    labels = listOf(R.string.gamecompat_mode_auto, R.string.gamecompat_mode_on, R.string.gamecompat_mode_off).map { stringResource(it) },
                    selected = settings.eyeFoveation.ordinal,
                    onSelect = { onEyeFoveationChosen(app.gameport.core.model.EyeFoveationMode.entries[it]) },
                )
                if (showHaptics) ChoiceCard(
                    title = stringResource(R.string.gamecompat_haptics),
                    icon = Icons.Filled.Vibration,
                    text = stringResource(R.string.gamecompat_haptics_legend),
                    labels = listOf(R.string.gamecompat_haptics_normal, R.string.gamecompat_haptics_light, R.string.gamecompat_haptics_strong, R.string.gamecompat_mode_off).map { stringResource(it) },
                    selected = app.gameport.core.model.HapticsStrength.CHOICES.indexOf(settings.hapticsPercent).coerceAtLeast(0),
                    onSelect = { onHapticsChosen(app.gameport.core.model.HapticsStrength.CHOICES[it]) },
                )
                // The words come from the developer's console, in French or in English.
                val french = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "fr"
                workarounds.forEach { row ->
                    ChoiceCard(
                        title = row.text.name(french),
                        icon = Icons.Filled.Tune,
                        text = row.text.text(french),
                        labels = listOf(R.string.gamecompat_mode_auto, R.string.gamecompat_mode_on, R.string.gamecompat_mode_off).map { stringResource(it) },
                        selected = (settings.workarounds[row.id] ?: app.gameport.core.model.WorkaroundMode.AUTO).ordinal,
                        onSelect = { onWorkaroundChosen(row.id, app.gameport.core.model.WorkaroundMode.entries[it]) },
                        note = stringResource(R.string.gamecompat_workaround_auto).takeIf { row.listed && (settings.workarounds[row.id] ?: app.gameport.core.model.WorkaroundMode.AUTO) == app.gameport.core.model.WorkaroundMode.AUTO },
                    )
                }
                OfficialClientBox(officialClientOn, officialClientState, officialClientPaused, officialClientFits, officialClientOtherAccount, officialClientSetAside, onOfficialClientChosen)
                LanguageBox(settings.language, onLanguageChosen)
                if (showHandTilt) HandTiltBox(settings.handTilt, onHandTiltChosen)
                if (showOpenInVr) ChoiceCard(
                    title = stringResource(R.string.gamecompat_open_in_vr),
                    icon = Icons.Filled.ViewInAr,
                    text = stringResource(R.string.gamecompat_open_in_vr_legend),
                    labels = listOf(R.string.gamecompat_mode_auto, R.string.gamecompat_mode_off).map { stringResource(it) },
                    selected = if (settings.openInVr) 0 else 1,
                    onSelect = { onOpenInVrChosen(it == 0) },
                )
                if (showOvrPluginStandIn) ChoiceCard(
                    title = stringResource(R.string.gamecompat_ovrplugin),
                    icon = Icons.Filled.Speed,
                    text = stringResource(R.string.gamecompat_ovrplugin_legend),
                    labels = listOf(R.string.gamecompat_mode_auto, R.string.gamecompat_mode_on, R.string.gamecompat_mode_off).map { stringResource(it) },
                    selected = settings.ovrPluginStandIn.ordinal,
                    onSelect = { onOvrPluginStandInChosen(app.gameport.core.model.WorkaroundMode.entries[it]) },
                    note = stringResource(R.string.gamecompat_workaround_auto).takeIf { ovrPluginStandInHeld && settings.ovrPluginStandIn == app.gameport.core.model.WorkaroundMode.AUTO },
                )
                if (showPicoDisguise) ChoiceCard(
                    title = stringResource(R.string.gamecompat_pico_disguise),
                    icon = Icons.Filled.Masks,
                    text = stringResource(R.string.gamecompat_pico_disguise_legend),
                    labels = listOf(R.string.gamecompat_mode_off, R.string.gamecompat_mode_on).map { stringResource(it) },
                    selected = if (disguise.on) 1 else 0,
                    onSelect = { onPicoDisguiseChosen(it == 1) },
                    note = when {
                        disguise.byGeneral -> stringResource(R.string.gamecompat_pico_disguise_general)
                        disguise.keptOff -> stringResource(R.string.gamecompat_pico_disguise_kept_off)
                        else -> null
                    },
                )
                ChoiceCard(
                    title = stringResource(R.string.gamecompat_all_files),
                    icon = Icons.Filled.FolderOpen,
                    text = stringResource(R.string.gamecompat_all_files_legend),
                    labels = listOf(R.string.gamecompat_mode_off, R.string.gamecompat_mode_on).map { stringResource(it) },
                    selected = if (settings.allFilesAccess) 1 else 0,
                    onSelect = { onAllFilesAccessChosen(it == 1) },
                )
                // The choice of the controls is on the page of the controllers, where it shows what each button does: it is not repeated here. Only a game whose tables are not known yet
                // (nothing to choose between) keeps the switch that forces the Steam Frame's controls.
                if (!choice.choosable) {
                    UseFrameCard(
                        checked = mapping.useFrame,
                        onChecked = onUseFrameChanged,
                        // Only when the game ran and the layer saw no control for the Steam Frame's controllers.
                        warning = stringResource(R.string.controllers_use_frame_warning).takeIf { mapping.useFrame && mapping.noFrameControls },
                        hint = stringResource(R.string.controllers_offered_waiting).takeIf { choice.waitingForLaunch },
                    )
                }
        }
    }
}
