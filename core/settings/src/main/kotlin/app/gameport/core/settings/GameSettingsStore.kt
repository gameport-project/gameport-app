package app.gameport.core.settings

import android.content.Context
import app.gameport.core.model.EyeFoveationMode
import app.gameport.core.model.GameSettings
import app.gameport.core.model.Sharpness
import app.gameport.core.model.PlayerDefaults
import app.gameport.core.model.PassthroughMode
import app.gameport.core.model.PackageNameMode
import app.gameport.core.model.RecenterMode
import app.gameport.core.model.StoreDisguise
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

/**
 * Settings kept on the device: what applies to every game ([defaults]) and what a game overrides.
 * A game only holds its own height once the player set one; changing the defaults never touches it.
 */
@Singleton
class GameSettingsStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val appContext = context
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    /** When GamePort was last updated: a driver that failed before is tried again, as the new version may have what it lacked. */
    private fun updatedAt(): Long = runCatching { appContext.packageManager.getPackageInfo(appContext.packageName, 0).lastUpdateTime }.getOrDefault(0L)

    /**
     * A driver the player had picked and that was taken back before this version of GamePort: the update is a new try, so the choice is given back. An earlier version could
     * take a driver for failed that had never drawn. A choice made since removes the note of the failure.
     */
    private fun driverTakenBack(appId: Int): String? = prefs.getString("gpu_failed_$appId", null)
        // Failures noted by an earlier version did not say whether the driver was picked: a choice made at some point is the sign.
        ?.takeIf { prefs.getBoolean("gpu_failed_pick_$appId", prefs.getLong("gpu_at_$appId", 0) > 0) && prefs.getLong("gpu_failed_time_$appId", 0) < updatedAt() }

    private val changes = MutableStateFlow(0)
    private val _defaults = MutableStateFlow(readDefaults())

    val defaults: StateFlow<PlayerDefaults> = _defaults.asStateFlow()

    fun setDefaults(value: PlayerDefaults) {
        val height = value.heightCm.coerceIn(PlayerDefaults.HEIGHT_RANGE_CM)
        prefs.edit().putInt(KEY_DEFAULT_HEIGHT, height)
            .putString(KEY_DEFAULT_SHARPENING, value.sharpening.name.lowercase())
            .putInt(KEY_DEFAULT_SHARPEN_AREA, app.gameport.core.model.Sharpening.area(value.sharpenArea)).apply()
        _defaults.value = readDefaults()
        changes.value += 1
    }

    private fun sharpnessOf(key: String): Sharpness? = Sharpness.entries.firstOrNull { it.name.lowercase() == prefs.getString(key, null) }

    fun get(appId: Int): GameSettings = GameSettings(
        seated = prefs.getBoolean("seated_$appId", false),
        heightCm = if (prefs.contains("height_$appId")) prefs.getInt("height_$appId", 0) else null,
        recenter = recenterOf(appId),
        workarounds = app.gameport.core.model.Workarounds.KNOWN.mapNotNull { id ->
            app.gameport.core.model.WorkaroundMode.entries.firstOrNull { it.name.lowercase() == prefs.getString("workaround_${id}_$appId", null) }?.let { id to it }
        }.toMap(),
        eyeFoveation = eyeFoveationOf(appId),
        sharpening = sharpnessOf("sharpening_$appId"),
        sharpeningForced = prefs.getBoolean("sharpening_forced_$appId", false),
        sharpenArea = if (prefs.contains("sharpen_area_$appId")) prefs.getInt("sharpen_area_$appId", 0) else null,
        handTilt = app.gameport.core.model.HandTilt.parse(prefs.getString("hand_tilt_$appId", null)),
        foveation = prefs.getInt("foveation_$appId", -1).coerceIn(-1, 100),
        noFrameGeneration = prefs.getBoolean("no_framegen_$appId", false),
        language = prefs.getString("language_$appId", null)?.takeIf { key -> app.gameport.core.model.SteamLanguage.choices.any { it.first == key } }.orEmpty(),
        hapticsPercent = app.gameport.core.model.HapticsStrength.normalize(prefs.getInt("haptics_$appId", app.gameport.core.model.HapticsStrength.NORMAL)),
        resolutionPercent = app.gameport.core.model.PerformanceTuning.resolution(prefs.getInt("perf_res_screen_$appId", app.gameport.core.model.PerformanceTuning.DEFAULT_RESOLUTION)),
        refreshRate = app.gameport.core.model.PerformanceTuning.refreshRate(prefs.getInt("perf_refresh_$appId", 0)),
        cpuLevel = app.gameport.core.model.PerformanceTuning.level(prefs.getInt("perf_cpu_$appId", -1)),
        gpuLevel = app.gameport.core.model.PerformanceTuning.level(prefs.getInt("perf_gpu_$appId", -1)),
        performanceChangedAt = prefs.getLong("perf_changed_$appId", 0),
        openInVr = prefs.getBoolean("open_in_vr_$appId", true),
        gpuDriver = (prefs.getString("gpu_driver_$appId", null) ?: driverTakenBack(appId))?.takeIf { it == app.gameport.core.model.GpuDrivers.DEVICE || app.gameport.core.model.GpuDrivers.byId(it) != null }.orEmpty(),
        gpuDriverChosenAt = prefs.getLong("gpu_at_$appId", 0),
        gpuDriverFailed = prefs.getString("gpu_failed_$appId", null).takeIf { prefs.getLong("gpu_failed_time_$appId", 0) >= updatedAt() }.orEmpty(),
        ovrPluginStandIn = when {
            !prefs.contains("ovrplugin_stand_in_$appId") -> app.gameport.core.model.WorkaroundMode.AUTO
            prefs.getBoolean("ovrplugin_stand_in_$appId", false) -> app.gameport.core.model.WorkaroundMode.ON
            else -> app.gameport.core.model.WorkaroundMode.OFF
        },
        steamFramePlugin = prefs.getBoolean("steam_frame_plugin_$appId", true),
        officialClient = !prefs.getBoolean("official_client_off_$appId", false),
        passthrough = passthroughOf(appId),
        packageName = packageNameOf(appId),
        picoDisguise = StoreDisguise.choiceOf(if (prefs.contains("pico_disguise_$appId")) prefs.getBoolean("pico_disguise_$appId", false) else null),
        allFilesAccess = prefs.getBoolean("all_files_$appId", false),
        launchArguments = if (prefs.contains("launchargs_$appId")) prefs.getStringSet("launchargs_$appId", emptySet()).orEmpty().toSet() else null,
        channel = prefs.getString("channel_$appId", null)?.takeIf { it.isNotBlank() },
    )

    fun observe(appId: Int): Flow<GameSettings> = changes.map { get(appId) }

    /** The general setting gave this game the disguise for the store of the device, when it was installed or when the player had the installed games moved (see [StoreDisguise]). */
    fun disguiseGiven(appId: Int): Boolean = prefs.getBoolean("disguise_given_$appId", false)

    fun setDisguiseGiven(appId: Int, given: Boolean) {
        if (disguiseGiven(appId) == given) return
        if (given) prefs.edit().putBoolean("disguise_given_$appId", true).apply() else prefs.edit().remove("disguise_given_$appId").apply()
        changes.value += 1
    }

    /** Emits at every change of the settings of any game. */
    fun observeChanges(): Flow<Unit> = changes.map { }

    /** Whether the running game said GamePort cannot sharpen it at all on this device. */
    fun observeSharpeningUnavailable(appId: Int): Flow<Boolean> = changes.map { prefs.getBoolean("sharpening_unavailable_$appId", false) }

    fun setSharpeningUnavailable(appId: Int, unavailable: Boolean) {
        if (prefs.getBoolean("sharpening_unavailable_$appId", false) == unavailable) return
        prefs.edit().putBoolean("sharpening_unavailable_$appId", unavailable).apply()
        changes.value += 1
    }

    fun sharpeningUnavailable(appId: Int): Boolean = prefs.getBoolean("sharpening_unavailable_$appId", false)

    fun sharpeningStopped(appId: Int): Boolean = prefs.getBoolean("sharpening_stopped_$appId", false)

    /** Whether the running game said GamePort's sharpening stopped itself because it slowed this game. */
    fun observeSharpeningStopped(appId: Int): Flow<Boolean> = changes.map { prefs.getBoolean("sharpening_stopped_$appId", false) }

    /** Keeps what the running game said, and returns whether that changed anything. */
    fun setSharpeningStopped(appId: Int, stopped: Boolean): Boolean {
        if (prefs.getBoolean("sharpening_stopped_$appId", false) == stopped) return false
        prefs.edit().putBoolean("sharpening_stopped_$appId", stopped).apply()
        changes.value += 1
        return true
    }

    /**
     * What the device says about the image it shows, read from the system itself (no game has to run): the size of the screen for one eye, and the size the system
     * recommends to a game, which the platform keeps in a system setting ("1920*1920") or knows for the model. Null for what the device does not say.
     */
    fun eyeSides(platform: app.gameport.core.model.vr.VrPlatform?): EyeSides {
        // The screen's own size is its largest mode, not the one active at this moment: a Quest switches to a smaller mode (2752 by 1472 for both eyes) while it runs things, which would make
        // 100 % smaller than what the runtime gives a game by default.
        val display = (appContext.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager)?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
        val mode = runCatching { display?.supportedModes?.maxByOrNull { it.physicalWidth.toLong() * it.physicalHeight } }.getOrNull() ?: display?.mode
        // The screen holds both eyes side by side: one eye is half of its width when that is about twice its height.
        val screen = mode?.let {
            if (it.physicalWidth >= it.physicalHeight * 1.8) (it.physicalWidth / 2) to it.physicalHeight else it.physicalWidth to it.physicalHeight
        }?.takeIf { it.first > 0 && it.second > 0 }
        val fromSystem = platform?.recommendedEyeSizeSetting?.let { name ->
            runCatching { android.provider.Settings.Global.getString(appContext.contentResolver, name) }.getOrNull()
                ?.split('*')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 && it.all { side -> side > 0 } }?.let { it[0] to it[1] }
        }
        val recommended = fromSystem ?: platform?.defaultEyeSize(android.os.Build.MODEL)
        android.util.Log.i("GPPerf", "screen for one eye $screen, recommended $recommended (${if (fromSystem != null) "from the system" else "from the model"})")
        return EyeSides(screen?.first, screen?.second, recommended?.first, recommended?.second)
    }

    /**
     * What the screen exposes about its frame rates, read from the system (no game has to run): every whole rate its modes give, and for each the largest picture it comes
     * with, per eye. A rate that only comes with a smaller picture than the screen's own is the one the player is told about.
     */
    fun displayRates(): DisplayRates {
        val modes = runCatching {
            (appContext.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager)
                ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.supportedModes?.toList().orEmpty()
        }.getOrDefault(emptyList())
        // One eye is half of the width when the screen holds both side by side.
        fun eye(mode: android.view.Display.Mode) =
            if (mode.physicalWidth >= mode.physicalHeight * 1.8) (mode.physicalWidth / 2) to mode.physicalHeight else mode.physicalWidth to mode.physicalHeight
        val at = HashMap<Int, Pair<Int, Int>>()
        for (mode in modes) {
            val rate = Math.round(mode.refreshRate)
            val size = eye(mode)
            val known = at[rate]
            if (known == null || size.first * size.second > known.first * known.second) at[rate] = size
        }
        val best = at.values.maxByOrNull { it.first * it.second }
        return DisplayRates(at.keys.sorted(), at, best)
    }

    /**
     * Whether something else sets the graphics of this game: an app that does it by itself, is running (its accessibility service, which tells it a game started, is on)
     * and knows the game by the package name it has, or system properties that hold a value (set by that app, by adb, by another tool, for every game).
     */
    fun optimizerState(platform: app.gameport.core.model.vr.VrPlatform?, gamePackage: String?): OptimizerState {
        val services = runCatching { android.provider.Settings.Secure.getString(appContext.contentResolver, "enabled_accessibility_services") }.getOrNull().orEmpty()
        // Such an app knows a game by its package name: a game installed under a name of GamePort's own is one it knows nothing of, and does not touch.
        val known = gamePackage == null || !app.gameport.core.model.RenamedPackages.isOurs(gamePackage)
        if (known && platform?.optimizerPackages.orEmpty().any { services.contains("$it/") }) return OptimizerState.APP
        if (platform?.optimizerProperties.orEmpty().any { readSystemProperty(it).isNotEmpty() }) return OptimizerState.PROPERTIES
        return OptimizerState.NONE
    }

    private fun readSystemProperty(name: String): String = runCatching {
        val process = ProcessBuilder("getprop", name).redirectErrorStream(true).start()
        process.inputStream.bufferedReader().use { it.readText().trim() }
    }.getOrDefault("")

    /** The layer found, the last time the game ran, that the headset has no play area and gave the game a space that follows the recentering. */
    fun stageFallback(appId: Int): Flow<Boolean> = changes.map { prefs.getBoolean("stagefallback_$appId", false) }

    /** The account of the family whose copy of the game is used, picked by the player; null while none was picked (the signed-in account's own copy is used when there is one). */
    fun ownerChoice(appId: Int): Long? = if (prefs.contains("owner_$appId")) prefs.getLong("owner_$appId", 0L) else null

    fun observeOwnerChoice(appId: Int): Flow<Long?> = changes.map { ownerChoice(appId) }

    /** Whether the game was last patched as used through the family; null when it never was. What decides it is the copy picked (see [ownerChoice]). */
    fun familyPatched(appId: Int): Boolean? = if (prefs.contains("family_patched_$appId")) prefs.getBoolean("family_patched_$appId", false) else null

    fun setFamilyPatched(appId: Int, shared: Boolean) {
        prefs.edit().putBoolean("family_patched_$appId", shared).apply()
    }

    fun setOwnerChoice(appId: Int, accountId: Long) {
        prefs.edit().putLong("owner_$appId", accountId).apply()
        changes.value += 1
    }

    /** The player asked for the shader caches of this game to be put aside: the game does it when it starts (see the hook's GraphicsCache), then [graphicsCacheCleared] is called. */
    fun requestGraphicsCacheClear(appId: Int) {
        prefs.edit().putBoolean("clear_graphics_cache_$appId", true).apply()
    }

    /**
     * A size was chosen with an earlier version and the page has not told since what changed: before, a Unity game could draw a larger image than the one chosen, and now the size
     * chosen is the size drawn. Games with the default have nothing to tell.
     */
    fun resolutionChosenBeforeFix(appId: Int): Boolean = prefs.contains("perf_res_screen_$appId") && !prefs.getBoolean("perf_res_seen_$appId", false)

    fun resolutionNoticeSeen(appId: Int) {
        prefs.edit().putBoolean("perf_res_seen_$appId", true).remove("perf_res_from_$appId").apply()
    }

    /** The size this game was set to by the carry-over (see PerformanceTuning.carriedOver) came from this choice; null when it was not carried over. */
    fun resolutionCarriedFrom(appId: Int): Int? = if (prefs.contains("perf_res_from_$appId")) prefs.getInt("perf_res_from_$appId", 0) else null

    /** Puts the choice of a game right by what it really drew with the version before: the card of its page says so once. */
    fun carryResolutionOver(appId: Int, from: Int, to: Int) {
        prefs.edit().putInt("perf_res_screen_$appId", to).putInt("perf_res_from_$appId", from).putBoolean("perf_res_seen_$appId", false).putLong("perf_changed_$appId", System.currentTimeMillis()).apply()
        changes.value += 1
    }

    /**
     * The game did not start with the driver [id], given to it under [key]: it is not used again by itself, a choice of it by the player is taken back to Automatic, and it is kept
     * to say it. False when the player chose again meanwhile, or when it was already noted.
     */
    fun gpuDriverFailed(appId: Int, key: String, id: String): Boolean {
        val settings = get(appId)
        if (id.isEmpty() || !settings.isGpuDriverKey(id, key) || settings.gpuDriverFailed == id) return false
        val editor = prefs.edit().putString("gpu_failed_$appId", id).putLong("gpu_failed_time_$appId", System.currentTimeMillis())
        editor.putBoolean("gpu_failed_pick_$appId", settings.gpuDriver == id)
        if (settings.gpuDriver == id) editor.remove("gpu_driver_$appId")
        editor.apply()
        changes.value += 1
        return true
    }

    /** The player picked the current choice again: the message goes, and a driver that had failed gets a new try, under a new key. */
    fun clearGpuDriverFailure(appId: Int) {
        if (!prefs.contains("gpu_failed_$appId")) return
        prefs.edit().remove("gpu_failed_$appId").putLong("gpu_at_$appId", System.currentTimeMillis()).apply()
        changes.value += 1
    }

    fun graphicsCacheClearRequested(appId: Int): Boolean = prefs.getBoolean("clear_graphics_cache_$appId", false)

    fun graphicsCacheCleared(appId: Int) {
        prefs.edit().remove("clear_graphics_cache_$appId").apply()
    }

    /** The game has a palm pose action, as the layer saw it the last time the game ran: only then is a tilt of the hand offered. */
    fun palmAction(appId: Int): Flow<Boolean> = changes.map { prefs.getBoolean("palm_action_$appId", false) }

    fun setPalmAction(appId: Int, palm: Boolean) {
        if (prefs.getBoolean("palm_action_$appId", false) == palm) return
        if (palm) prefs.edit().putBoolean("palm_action_$appId", true).apply() else prefs.edit().remove("palm_action_$appId").apply()
        changes.value += 1
    }

    fun setStageFallback(appId: Int, fallback: Boolean) {
        if (prefs.getBoolean("stagefallback_$appId", false) == fallback) return
        // A new situation (the layer adapted the game again, or no longer does) is news again: what the player had seen is forgotten.
        prefs.edit().putBoolean("stagefallback_$appId", fallback).remove("stagefallbackseen_$appId").apply()
        changes.value += 1
    }

    /** True while the game is adapted by the layer and the player has not looked at it yet: the page of the game marks it until it is opened. */
    fun stageNotice(appId: Int): Flow<Boolean> = changes.map { prefs.getBoolean("stagefallback_$appId", false) && !prefs.getBoolean("stagefallbackseen_$appId", false) }

    /** The player opened what the mark was about: it goes, until the layer adapts the game again. */
    fun setStageNoticeSeen(appId: Int) {
        if (prefs.getBoolean("stagefallbackseen_$appId", false)) return
        prefs.edit().putBoolean("stagefallbackseen_$appId", true).apply()
        changes.value += 1
    }

    /** The eye height to give a game: its own height if it has one, else the defaults'. */
    fun eyeHeightCm(appId: Int): Int = get(appId).eyeHeightCm(defaults.value)

    fun set(appId: Int, settings: GameSettings) {
        val before = get(appId)
        val editor = prefs.edit().putBoolean("seated_$appId", settings.seated)
        if (before.resolutionPercent != settings.resolutionPercent || before.refreshRate != settings.refreshRate || before.cpuLevel != settings.cpuLevel || before.gpuLevel != settings.gpuLevel) {
            editor.putLong("perf_changed_$appId", System.currentTimeMillis())
        }
        if (before.gpuDriver != settings.gpuDriver) {
            val now = System.currentTimeMillis()
            editor.putLong("gpu_at_$appId", now).putLong("perf_changed_$appId", now).remove("gpu_failed_$appId")
            if (settings.gpuDriver == app.gameport.core.model.GpuDrivers.AUTOMATIC) editor.remove("gpu_driver_$appId") else editor.putString("gpu_driver_$appId", settings.gpuDriver)
        }
        val height = settings.heightCm
        // Automatic is the absence of a choice.
        app.gameport.core.model.Workarounds.KNOWN.forEach { id ->
            val mode = settings.workarounds[id]
            if (mode == null || mode == app.gameport.core.model.WorkaroundMode.AUTO) editor.remove("workaround_${id}_$appId") else editor.putString("workaround_${id}_$appId", mode.name.lowercase())
        }
        // The key of the trial, when the option was off unless turned on: the account it named is not needed any more.
        editor.remove("official_client_$appId")
        if (settings.officialClient) editor.remove("official_client_off_$appId") else editor.putBoolean("official_client_off_$appId", true)
        when (settings.recenter) {
            RecenterMode.AUTO -> editor.remove("recenter_$appId")
            RecenterMode.ON -> editor.putString("recenter_$appId", "on")
            RecenterMode.OFF -> editor.putString("recenter_$appId", "off")
        }
        // Automatic is the absence of a choice.
        when (settings.eyeFoveation) {
            EyeFoveationMode.AUTO -> editor.remove("eye_foveation_$appId")
            EyeFoveationMode.ON -> editor.putString("eye_foveation_$appId", "on")
            EyeFoveationMode.OFF -> editor.putString("eye_foveation_$appId", "off")
        }
        // No choice is the absence of a value: the game then follows the defaults.
        if (settings.sharpeningForced) editor.putBoolean("sharpening_forced_$appId", true) else editor.remove("sharpening_forced_$appId")
        settings.sharpening?.let { editor.putString("sharpening_$appId", it.name.lowercase()) } ?: editor.remove("sharpening_$appId")
        settings.sharpenArea?.let { editor.putInt("sharpen_area_$appId", app.gameport.core.model.Sharpening.area(it)) } ?: editor.remove("sharpen_area_$appId")
        // The device's language is the absence of a choice.
        if (settings.language.isEmpty()) editor.remove("language_$appId") else editor.putString("language_$appId", settings.language)
        // No tilt is the absence of a choice.
        if (!settings.noFrameGeneration) editor.remove("no_framegen_$appId") else editor.putBoolean("no_framegen_$appId", true)
        if (settings.foveation < 0) editor.remove("foveation_$appId") else editor.putInt("foveation_$appId", settings.foveation)
        if (settings.handTilt.isNone) editor.remove("hand_tilt_$appId") else editor.putString("hand_tilt_$appId", settings.handTilt.layerText)
        // The game's own strength is the absence of a choice.
        if (settings.hapticsPercent == app.gameport.core.model.HapticsStrength.NORMAL) editor.remove("haptics_$appId") else editor.putInt("haptics_$appId", settings.hapticsPercent)
        // What leaves the graphics as they are is the absence of a choice.
        if (settings.resolutionPercent == app.gameport.core.model.PerformanceTuning.DEFAULT_RESOLUTION) editor.remove("perf_res_screen_$appId").remove("perf_res_seen_$appId")
        else editor.putInt("perf_res_screen_$appId", settings.resolutionPercent)
        // A size the player has just chosen is chosen with what the page tells now: no earlier-version note for it.
        if (before.resolutionPercent != settings.resolutionPercent && settings.resolutionPercent != app.gameport.core.model.PerformanceTuning.DEFAULT_RESOLUTION) editor.putBoolean("perf_res_seen_$appId", true)
        if (settings.refreshRate == 0) editor.remove("perf_refresh_$appId") else editor.putInt("perf_refresh_$appId", settings.refreshRate)
        if (settings.cpuLevel == -1) editor.remove("perf_cpu_$appId") else editor.putInt("perf_cpu_$appId", settings.cpuLevel)
        if (settings.gpuLevel == -1) editor.remove("perf_gpu_$appId") else editor.putInt("perf_gpu_$appId", settings.gpuLevel)
        // No pick is the absence of a choice, an empty pick is a choice of none.
        settings.launchArguments?.let { editor.putStringSet("launchargs_$appId", it) } ?: editor.remove("launchargs_$appId")
        // Automatic is the absence of a choice: only a no is written.
        if (settings.openInVr) editor.remove("open_in_vr_$appId") else editor.putBoolean("open_in_vr_$appId", false)
        if (settings.ovrPluginStandIn == app.gameport.core.model.WorkaroundMode.AUTO) editor.remove("ovrplugin_stand_in_$appId")
        else editor.putBoolean("ovrplugin_stand_in_$appId", settings.ovrPluginStandIn == app.gameport.core.model.WorkaroundMode.ON)
        if (settings.steamFramePlugin) editor.remove("steam_frame_plugin_$appId") else editor.putBoolean("steam_frame_plugin_$appId", false)
        // Automatic is the absence of a choice.
        when (settings.passthrough) {
            PassthroughMode.AUTO -> editor.remove("passthrough_$appId")
            PassthroughMode.ON -> editor.putString("passthrough_$appId", "on")
            PassthroughMode.OFF -> editor.putString("passthrough_$appId", "off")
        }
        // Automatic is the absence of a choice.
        when (settings.packageName) {
            PackageNameMode.AUTO -> editor.remove("package_name_$appId")
            PackageNameMode.ON -> editor.putString("package_name_$appId", "on")
            PackageNameMode.OFF -> editor.putString("package_name_$appId", "off")
        }
        // Automatic is the absence of a choice; a no is written, so that the general setting leaves the game alone.
        StoreDisguise.storedOf(settings.picoDisguise)?.let { editor.putBoolean("pico_disguise_$appId", it) } ?: editor.remove("pico_disguise_$appId")
        // Off is the absence of a choice: only a yes is written.
        if (settings.allFilesAccess) editor.putBoolean("all_files_$appId", true) else editor.remove("all_files_$appId")
        // The normal channel is the absence of a choice.
        settings.channel?.let { editor.putString("channel_$appId", it) } ?: editor.remove("channel_$appId")
        if (height == null) editor.remove("height_$appId") else editor.putInt("height_$appId", height.coerceIn(PlayerDefaults.HEIGHT_RANGE_CM))
        editor.apply()
        changes.value += 1
    }

    /** A choice written before the automatic mode was a yes only: an old "true" is still a yes, an old "false" was no choice. */
    private fun recenterOf(appId: Int): RecenterMode = when (prefs.all["recenter_$appId"]) {
        "on", true -> RecenterMode.ON
        "off" -> RecenterMode.OFF
        else -> RecenterMode.AUTO
    }

    private fun eyeFoveationOf(appId: Int): EyeFoveationMode = when (prefs.all["eye_foveation_$appId"]) {
        "on" -> EyeFoveationMode.ON
        "off" -> EyeFoveationMode.OFF
        else -> EyeFoveationMode.AUTO
    }

    /** A choice written when it was only a switch: an old "true" is a yes. */
    private fun passthroughOf(appId: Int): PassthroughMode = when (prefs.all["passthrough_$appId"]) {
        "on", true -> PassthroughMode.ON
        "off" -> PassthroughMode.OFF
        else -> PassthroughMode.AUTO
    }

    /** Automatic is the absence of a choice: the game is installed under GamePort's own name only where the headset refuses a re-signed one. */
    private fun packageNameOf(appId: Int): PackageNameMode = when (prefs.all["package_name_$appId"]) {
        "on" -> PackageNameMode.ON
        "off" -> PackageNameMode.OFF
        else -> PackageNameMode.AUTO
    }

    private fun readDefaults() = PlayerDefaults(
        prefs.getInt(KEY_DEFAULT_HEIGHT, PlayerDefaults.DEFAULT_HEIGHT_CM),
        sharpnessOf(KEY_DEFAULT_SHARPENING) ?: Sharpness.OFF,
        prefs.getInt(KEY_DEFAULT_SHARPEN_AREA, app.gameport.core.model.Sharpening.AREA_DEFAULT),
    )

    private companion object {
        const val PREFS = "gameport_game_settings"
        const val KEY_DEFAULT_HEIGHT = "default_height"
        const val KEY_DEFAULT_SHARPENING = "default_sharpening"
        const val KEY_DEFAULT_SHARPEN_AREA = "default_sharpen_area"
    }
}

/** The size, in pixels, of the screen for one eye and of the image the system recommends to a game; null when the device does not say. */
data class EyeSides(val screenWidth: Int?, val screenHeight: Int?, val recommendedWidth: Int?, val recommendedHeight: Int?) {
    val screen: Pair<Int, Int>? get() = if (screenWidth != null && screenHeight != null) screenWidth to screenHeight else null
    val recommended: Pair<Int, Int>? get() = if (recommendedWidth != null && recommendedHeight != null) recommendedWidth to recommendedHeight else null
}

/** What sets the graphics of the games besides GamePort: nothing, an app that is running, or system properties that hold a value. */
enum class OptimizerState { NONE, APP, PROPERTIES }

/** The whole frame rates a screen exposes, the largest picture (per eye) each comes with, and the largest of all; empty when the device says nothing. */
data class DisplayRates(val rates: List<Int>, val resolutionAt: Map<Int, Pair<Int, Int>>, val best: Pair<Int, Int>?) {
    /** The picture a rate comes with when it is smaller than the best one, else null: what the player is told before choosing it. */
    fun lowerResolutionAt(rate: Int): Pair<Int, Int>? {
        val at = resolutionAt[rate] ?: return null
        val top = best ?: return null
        return at.takeIf { it.first * it.second < top.first * top.second }
    }
}
