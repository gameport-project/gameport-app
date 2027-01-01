package app.gameport.feature.game

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.gameport.core.model.ControllerMapping
import app.gameport.core.model.GameSettings
import app.gameport.core.install.GameInstallRepository
import app.gameport.core.model.PassthroughGames
import app.gameport.core.model.PassthroughMode
import app.gameport.core.model.RecenterMode
import app.gameport.core.settings.ControllerMappingStore
import app.gameport.core.settings.GameDefaults
import app.gameport.core.settings.GameSettingsStore
import app.gameport.core.steam.SteamLibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** One workaround of the page: its id, its words and whether it is switched on by itself for this game (the developer's list, or what the game ships). */
data class WorkaroundRow(val id: String, val text: app.gameport.core.model.WorkaroundText, val listed: Boolean)

/** What can be turned on for one game that does not work as it should: a switch the player does not touch follows what is known of the game. */
@HiltViewModel
class GameCompatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    library: SteamLibraryRepository,
    private val controllers: ControllerMappingStore,
    private val settings: GameSettingsStore,
    private val gameDefaults: GameDefaults,
    private val installer: GameInstallRepository,
    private val auth: app.gameport.core.steam.SteamAuthRepository,
    private val officialClientFiles: app.gameport.core.install.OfficialClientFiles,
    private val officialClientStore: app.gameport.core.settings.OfficialClientStore,
    device: app.gameport.core.device.DeviceProfile,
) : ViewModel() {
    private val appId = savedStateHandle.toRoute<GameCompatRoute>().appId

    /** The headset family this device is (`pico`, `meta`, `openxr`), null when it is not a headset. */
    private val deviceFamily: String? = device.vrPlatform?.id

    val gameName: StateFlow<String> = library.observeGame(appId)
        .map { it?.name.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), "")

    val mapping: StateFlow<ControllerMapping> = controllers.observe(appId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, controllers.get(appId))

    val gameSettings: StateFlow<GameSettings> = settings.observe(appId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, settings.get(appId))

    /** The layer gave the game a space that follows the recentering by itself, because the headset has no play area. */
    val stageFallback: StateFlow<Boolean> = settings.stageFallback(appId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * Whether to offer the choice of opening the game itself in VR: when the game holds the entry the patch gave it, or when the player turned it off
     * (to be able to turn it on again). Nothing is offered for a game that never needed it.
     */
    val showOpenInVr: StateFlow<Boolean> = combine(installer.observeVrGameActivityEntry(appId), gameSettings) { entry, chosen -> entry || !chosen.openInVr }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** The choice of the stand-in for Meta's OVRPlugin is offered on any headset, as the other workarounds. */
    val showOvrPluginStandIn: Boolean = device.isHeadset

    /** True when the installed game holds the stand-in GamePort gave it: said on the page when it was given by itself. */
    val ovrPluginStandInHeld: StateFlow<Boolean> = installer.observeOvrPluginStandIn(appId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** Set when a copy of the game would go with saves that are not known to be on Steam: nothing was done, and the player decides. */
    val savesQuestion: StateFlow<app.gameport.core.model.SavesQuestion?> = installer.savesQuestions.map { it[appId] }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun onSavesGoOn() = installer.goOnWithoutSaves(appId)

    fun onSavesAskAgain() = installer.askSavesAgain(appId)

    /** True when the player chose to leave an older copy of the game beside it. */
    val keptCopy: StateFlow<Boolean> = installer.observeKeptCopies().map { appId in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    fun onKeptCopyLook() = installer.askAboutLeftCopy(appId)

    fun onSavesLeave() = installer.leaveCopyAsItIs(appId)

    /** The disguise of the name and the logo is offered where the system can block a game it takes for one of its store's: a Pico, a Quest from Horizon OS 2.10. */
    val showPicoDisguise: Boolean = installer.storeDisguiseAvailable

    /** The state of the disguise in force, whether it was chosen for this game or given by the general setting. */
    val disguise: StateFlow<app.gameport.core.model.DisguiseState> = installer.observeDisguise(appId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, app.gameport.core.model.DisguiseState(on = gameSettings.value.picoDisguise == app.gameport.core.model.WorkaroundMode.ON))

    /**
     * On gives the game GamePort's name and logo (a change patches it again, which applies it). Off is written down even for a game that has no disguise: the general setting then
     * leaves it alone. A choice that is already in force patches nothing.
     */
    fun onPicoDisguiseChosen(on: Boolean) {
        val chosen = if (on) app.gameport.core.model.WorkaroundMode.ON else app.gameport.core.model.WorkaroundMode.OFF
        if (gameSettings.value.picoDisguise == chosen) return
        val before = installer.disguiseState(appId).on
        // The disguise goes with a name of GamePort's own, as on the card of a blocked game: with its own name the game would only be patched in place, and still be known by the system.
        val current = gameSettings.value
        settings.set(appId, current.copy(picoDisguise = chosen, packageName = if (on) app.gameport.core.model.PackageNameMode.ON else current.packageName))
        if (before != on) installer.repatch(appId)
    }

    /** On adds the permission to reach all the files of the device to the game's manifest, off takes away the one GamePort added: the game is patched again either way. */
    fun onAllFilesAccessChosen(on: Boolean) {
        if (gameSettings.value.allFilesAccess == on) return
        settings.set(appId, gameSettings.value.copy(allFilesAccess = on))
        installer.repatch(appId)
    }

    /** The choice of the foveation that follows the eyes is offered on a Pico, where a runtime may crash on it when the device has no eye tracking. */
    val showEyeFoveation: Boolean = device.vrPlatform?.id == "pico"

    fun onEyeFoveationChosen(mode: app.gameport.core.model.EyeFoveationMode) = settings.set(appId, gameSettings.value.copy(eyeFoveation = mode))

    /** The strength of the controllers' vibration is offered on any headset: it applies to every game, and the game's own is the first choice. */
    val showHaptics: Boolean = device.isHeadset

    fun onHapticsChosen(percent: Int) = settings.set(appId, gameSettings.value.copy(hapticsPercent = percent))

    /** The tilt of the hands is offered only for a game the layer saw bind a palm pose, the last time it ran. */
    val showHandTilt: StateFlow<Boolean> = settings.palmAction(appId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** None is the default; a game that is running takes the change within a second, with no new patch. */
    fun onHandTiltChosen(tilt: app.gameport.core.model.HandTilt) = settings.set(appId, gameSettings.value.copy(handTilt = tilt))

    fun onWorkaroundChosen(id: String, mode: app.gameport.core.model.WorkaroundMode) =
        settings.set(appId, gameSettings.value.copy(workarounds = gameSettings.value.workarounds + (id to mode)))

    /** Whether Valve's own Steam client is on this device yet, for the games that have it on. */
    val officialClientState: StateFlow<app.gameport.core.install.OfficialClientFiles.State> = officialClientFiles.state

    /** The developer paused the official client, for every game or for this one: the player's choice is kept, and does nothing meanwhile. */
    val officialClientPaused: StateFlow<Boolean> = gameDefaults.lists.map { it.pausesOfficialClient(appId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, gameDefaults.list.pausesOfficialClient(appId))

    /** False when the game was patched before the official client could run next to the stand-in: the choice then waits for the next patch. */
    val officialClientFits: StateFlow<Boolean> = installer.observeSteamDuo(appId).map { it != false }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    /** The player's choice: on unless turned off for this game. */
    val officialClientOn: StateFlow<Boolean> = gameSettings.map { it.officialClient }
        .stateIn(viewModelScope, SharingStarted.Eagerly, gameSettings.value.officialClient)

    /** The installed game was prepared for another account than the signed-in one: it is not given the session (see [app.gameport.core.model.OfficialSteamClient]). */
    val officialClientOtherAccount: StateFlow<Boolean> = combine(installer.observeSteamDuo(appId), auth.authState) { _, _ ->
        officialClientFiles.offBecause(appId) == app.gameport.core.model.OfficialClientOff.OTHER_ACCOUNT && installer.runsSteamDuo(appId) == true
    }.flowOn(kotlinx.coroutines.Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** Set aside for this game after runs that ended early or crashed in the client. */
    val officialClientSetAside: StateFlow<Boolean> = officialClientStore.book.map { it.setAside(appId, officialClientFiles.trialBuild) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    fun onOfficialClientChosen(on: Boolean) {
        settings.set(appId, gameSettings.value.copy(officialClient = on))
        // Chosen again: what set it aside before no longer counts.
        officialClientStore.update { it.chosenAgain(appId) }
        officialClientFiles.settle()
    }

    /**
     * The workarounds this version can do and the developer's console describes, each with whether the list, or what the game ships, switches it on for this game here.
     * What the game ships is looked at once, away from the main thread: it opens the installed APKs.
     */
    val workarounds: StateFlow<List<WorkaroundRow>> = flow {
        val family = deviceFamily ?: return@flow
        val detected = installer.detectedWorkarounds(appId, family)
        emitAll(gameDefaults.lists.map { list ->
            val listed = list.workaroundsFor(appId, family) + detected + app.gameport.core.model.Workarounds.builtIn(appId)
            app.gameport.core.model.Workarounds.KNOWN.filter { it in app.gameport.core.model.Workarounds.PLAYER_CHOICE }.mapNotNull { id -> (list.workarounds[id] ?: app.gameport.core.model.Workarounds.DEFAULT_TEXT[id])?.let { WorkaroundRow(id, it, id in listed) } }
        })
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun onLanguageChosen(key: String) = settings.set(appId, gameSettings.value.copy(language = key))

    fun onUseFrameChanged(useFrame: Boolean) = controllers.setUseFrame(appId, useFrame)

    /** The VR platform of this device (`pico`, `meta`, `openxr`), null where there is no VR: the section about the controllers offered to the game depends on it. */
    val controllerDeviceFamily: String? = device.controllerFamily

    /** The controllers the player asks the game to be given, from its next start. */

    /** Automatic leaves it to GamePort; on and off are the player's choice, kept even where GamePort would have decided otherwise. */
    fun onRecenterChosen(mode: RecenterMode) = settings.set(appId, gameSettings.value.copy(recenter = mode))

    /** Automatic gives the game's own activity the VR entry, off takes it away. Either way the game is patched again, which is what applies the choice. */
    fun onOpenInVrChosen(automatic: Boolean) {
        if (gameSettings.value.openInVr == automatic) return
        settings.set(appId, gameSettings.value.copy(openInVr = automatic))
        installer.repatch(appId)
    }

    /** Whether the game declares the headset's passthrough feature: automatic follows the list of games known to need it. A change patches the game again, which applies it. */
    fun onPassthroughChosen(mode: PassthroughMode) {
        val told = gameDefaults.list.passthrough
        val before = PassthroughGames.declared(gameSettings.value.passthrough, appId, deviceFamily, told)
        settings.set(appId, gameSettings.value.copy(passthrough = mode))
        if (PassthroughGames.declared(mode, appId, deviceFamily, told) != before) installer.repatch(appId)
    }

    /** True when the list, and not the player, gives this game the declaration. */
    val passthroughListed: Boolean get() = PassthroughGames.wanted(appId, deviceFamily, gameDefaults.list.passthrough)

    /** True when this device refuses a game whose package name it knows but whose signature is not the one it signed (see [app.gameport.core.model.RenamedPackages]). */
    val refusesReSignedGames: Boolean = device.vrPlatform?.refusesReSignedGames == true

    /** True when the game is on the device under a name that is not the one it must have now: installing it again applies the choice. */
    val renameNeeded: StateFlow<Boolean> = installer.observeRenameNeeded(appId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * Whether the game is installed under a name of GamePort's own: automatic follows this device (the ones whose store refuses a re-signed game get it), on and
     * off are the player's choice. A change that moves the game to the other name installs it again, which leaves what it kept on this device behind.
     */
    fun onPackageNameChosen(mode: app.gameport.core.model.PackageNameMode) {
        if (gameSettings.value.packageName == mode) return
        val before = installer.renamedPackageFor(appId)
        settings.set(appId, gameSettings.value.copy(packageName = mode))
        if (installer.renamedPackageFor(appId) != before) installer.repatch(appId)
    }

    /** Automatic gives the game the stand-in when it needs one, on gives it anyway, off takes away the one GamePort gave. The game is patched again, which applies the choice. */
    fun onOvrPluginStandInChosen(mode: app.gameport.core.model.WorkaroundMode) {
        if (gameSettings.value.ovrPluginStandIn == mode) return
        settings.set(appId, gameSettings.value.copy(ovrPluginStandIn = mode))
        installer.repatch(appId)
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
