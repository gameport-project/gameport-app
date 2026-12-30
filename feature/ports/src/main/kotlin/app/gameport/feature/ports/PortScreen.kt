package app.gameport.feature.ports

import app.gameport.core.designsystem.component.portErrorText
import app.gameport.core.install.ExpansionStorageAccess
import app.gameport.core.install.SharedStorageAccess
import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.DeviceCompat
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.inLanguage
import app.gameport.core.catalog.sourcePlatforms
import app.gameport.core.designsystem.component.BackButton
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.DangerTrashButton
import app.gameport.core.designsystem.layout.FadingArtwork
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.designsystem.layout.liftedShadow
import app.gameport.core.designsystem.layout.pullUp
import app.gameport.core.model.SteamImages
import app.gameport.core.ports.PortError
import app.gameport.core.ports.PortInstallState
import java.util.Locale

// The same measures as the page of a game, so a port reads as one.
private val COMPACT_WIDTH = 600.dp
private val CONTENT_OVERLAP = 98.dp
private val HERO_HEIGHT = 320.dp
private val ACTION_HEIGHT = 48.dp
private val COVER_WIDTH = 190.dp
private val COVER_HEIGHT = 285.dp

/** One port, laid out as the page of a game: its artwork fading into the backdrop, its cover over the edge, what it is, and what to do. */
@Composable
fun PortScreen(onBack: () -> Unit, viewModel: PortViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    androidx.lifecycle.compose.LifecycleResumeEffect(viewModel) {
        viewModel.onShown()
        onPauseOrDispose { }
    }
    // In a Scaffold, as the other pages: that is what gives the text the colors of the application.
    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val entry = ui.entry
            if (entry == null) {
                BackButton(onClick = onBack, modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp))
                if (ui.loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                PortPage(ui, entry, viewModel)
                // Over the page, not in it: it stays at the top when the page scrolls, as on the page of a game.
                BackButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 32.dp, vertical = 16.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortPage(ui: PortUi, entry: PortEntry, viewModel: PortViewModel) {
    val manifest = entry.manifest
    val context = LocalContext.current
    val artworkHeight = (LocalConfiguration.current.screenHeightDp * ARTWORK_SHARE).dp
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Box(Modifier.fillMaxWidth().height(HERO_HEIGHT)) {
            (manifest.media.hero ?: manifest.media.cover)?.let { FadingArtwork(app.gameport.core.model.Art(it.url), artworkHeight) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().pullUp(CONTENT_OVERLAP)) {
            val compact = maxWidth < COMPACT_WIDTH
            val focusGame = ui.focus?.let { id -> manifest.data?.sources?.firstOrNull { it.id == id } }
            val focusName = focusGame?.label?.inLanguage(Locale.getDefault().language)?.ifEmpty { null } ?: manifest.name
            // The cover, and under it which headsets the port is for, as the size of a game is under its cover.
            val side: @Composable ColumnScope.() -> Unit = {
                // As on the page of a game: the column is lifted once, the cover first, and what is under it follows it up.
                Column(Modifier.pullUp(COVER_HEIGHT / 2).width(COVER_WIDTH), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.width(COVER_WIDTH).height(COVER_HEIGHT).liftedShadow(14.dp)) {
                        if (focusGame != null) {
                            // The page of one game of the port: the cover of that game.
                            GameImage(
                                art = app.gameport.core.model.Art(SteamImages.asset(focusGame.appId ?: 0, "library_600x900.jpg"), listOfNotNull(SteamImages.asset(focusGame.appId ?: 0, "header.jpg"))),
                                contentDescription = focusName,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)),
                            )
                        } else manifest.media.cover?.let {
                            GameImage(art = app.gameport.core.model.Art(it.url), contentDescription = manifest.name, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)))
                        }
                    }
                    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.port_compat_title), style = MaterialTheme.typography.titleSmall)
                        manifest.compat.forEach { CompatLine(it, Locale.getDefault().language) }
                    }
                    AboutCard(entry)
                }
            }
            val details: @Composable ColumnScope.() -> Unit = {
                Text(focusName, style = MaterialTheme.typography.headlineLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // On the page of a game, the port it is played with.
                    if (focusGame != null) GlassChip(stringResource(R.string.game_via, manifest.name))
                    CompatibilityChip(entry.compatibility)
                    ui.version?.let { GlassChip(stringResource(app.gameport.core.designsystem.R.string.port_version, it)) }
                    app.gameport.core.ports.availableVersion(ui.update.appTag, ui.version)?.let { GlassChip(stringResource(app.gameport.core.designsystem.R.string.port_version_available, it)) }
                    if (ui.preRelease) GlassChip(stringResource(R.string.port_pre_release), contentColor = PortColors.Warning, accent = PortColors.Warning)
                    GlassChip(stringResource(categoryName(manifest.category)))
                    manifest.sourcePlatforms.forEach { SourceChip(it) }
                }
                Text(manifest.summary.inLanguage(Locale.getDefault().language), style = MaterialTheme.typography.bodyLarge)
                val gameLanguage by viewModel.gameLanguage.collectAsStateWithLifecycle()
                Actions(
                    ui, entry,
                    github = {
                        manifest.links.repo?.let { repo ->
                            GlassButton(onClick = { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(repo)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }, modifier = Modifier.height(ACTION_HEIGHT)) {
                                Icon(GithubIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                                Text(stringResource(R.string.port_github), modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                        // The language of the voices and texts of the games downloaded from Steam: only where there is something to download.
                        if (manifest.data?.sources.orEmpty().any { it.type == "steam" }) LanguageButton(gameLanguage, viewModel::onGameLanguage)
                    },
                    onInstall = viewModel::onInstall,
                    onCancel = viewModel::onCancel,
                    onReopenConfirmation = viewModel::onReopenConfirmation,
                    onRetry = viewModel::onRetry,
                    onDismissError = viewModel::onDismissError,
                    onUninstall = viewModel::onUninstall,
                    onUpdate = viewModel::onUpdate,
                    onSignIn = viewModel::onSignIn,
                    onAllowFiles = {
                        if (SharedStorageAccess.usesPermission()) ExpansionStorageAccess.openSettings(context)
                        else runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                    onPlay = { viewModel.launchIntent()?.let { runCatching { context.startActivity(it) }.onFailure { if (it !is ActivityNotFoundException) throw it } } },
                )
                if (entry.withdrawn) Text(stringResource(R.string.port_withdrawn), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PortPlayersCard(installed = ui.installed, version = ui.version)
                ToProvide(ui, entry)
                HintsCard(entry)
                GamesCard(ui, entry, viewModel::onGetGame, viewModel::onImportFolder) { appId ->
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://store.steampowered.com/app/$appId")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                PortCards(entry)
            }
            if (compact) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    side()
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp), content = details)
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Top) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp), content = side)
                    Column(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = details)
                }
            }
        }
    }
}

@Composable
private fun Actions(
    ui: PortUi,
    entry: PortEntry,
    github: (@Composable () -> Unit)?,
    onInstall: () -> Unit,
    onCancel: () -> Unit,
    onReopenConfirmation: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onUninstall: () -> Unit,
    onUpdate: () -> Unit,
    onSignIn: () -> Unit,
    onAllowFiles: () -> Unit,
    onPlay: () -> Unit,
) {
    val state = ui.install
    val hasSteamData = entry.manifest.data?.sources.orEmpty().any { it.type == "steam" }
    when {
        state is PortInstallState.Failed -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(portErrorText(state), color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                when (state.error) {
                    // What is missing is one tap away: the account, or the permission.
                    PortError.NOT_SIGNED_IN -> Button(onClick = onSignIn, modifier = Modifier.height(ACTION_HEIGHT)) { Text(stringResource(R.string.port_sign_in)) }
                    PortError.NEEDS_STORAGE_ACCESS -> Button(onClick = onAllowFiles, modifier = Modifier.height(ACTION_HEIGHT)) { Text(stringResource(if (SharedStorageAccess.usesPermission()) R.string.port_allow_storage else R.string.port_allow_files)) }
                    // Another folder has to be chosen, or nothing can be done from here.
                    PortError.NOT_INSTALLABLE, PortError.MANUAL_NOT_FOUND, PortError.MANUAL_OVERLAP -> Unit
                    else -> Button(onClick = onRetry, modifier = Modifier.height(ACTION_HEIGHT)) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.port_retry), modifier = Modifier.padding(start = 8.dp))
                    }
                }
                GlassButton(onClick = onDismissError) { Text(stringResource(R.string.port_cancel)) }
            }
        }
        state != null -> PortInstallProgress(state, hasSteamData, onCancel, onReopenConfirmation)
        // Playable: the port is there and so are the games it needs. Otherwise the same button does what is missing, in the order it must be done.
        // Without the files only the player can bring it is not said to be playable, and can still be opened: several choose them inside.
        ui.canOpen -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (ui.ready) Button(onClick = onPlay, modifier = Modifier.height(ACTION_HEIGHT)) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text(stringResource(R.string.port_play))
            } else Button(onClick = onPlay, modifier = Modifier.height(ACTION_HEIGHT)) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.port_open), modifier = Modifier.padding(start = 8.dp))
            }
            github?.invoke()
            // Says what it brings: the voices only, or a newer version.
            if (ui.update.any) GlassButton(onClick = onUpdate, modifier = Modifier.height(ACTION_HEIGHT)) {
                Text(stringResource(if (!ui.update.app && ui.update.voices.containsAll(ui.update.games)) R.string.port_update_voices else R.string.port_update))
            }
            DangerTrashButton(onClick = onUninstall, contentDescription = stringResource(R.string.port_uninstall))
        }
        else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onInstall, enabled = entry.installable, modifier = Modifier.height(ACTION_HEIGHT)) { Text(stringResource(R.string.port_install)) }
                github?.invoke()
            }
            if (!entry.installable && !entry.withdrawn) {
                Text(stringResource(R.string.port_not_installable_reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** What only the player can bring, and is not known to be there: what it is, and where it goes. */
@Composable
private fun ToProvide(ui: PortUi, entry: PortEntry) {
    if (!ui.canOpen || ui.toProvide.isEmpty()) return
    val language = Locale.getDefault().language
    val data = entry.manifest.data ?: return
    val names = ui.toProvide.map { it.source.label.inLanguage(language).ifEmpty { it.source.id } }
    val choice = ui.toProvide.size > 1 && ui.toProvide.all { it.source.id in data.anyOf }
    val path = data.destination?.path.orEmpty()
    Card(stringResource(R.string.port_provide_title)) {
        Text(
            if (choice) stringResource(R.string.port_provide_one_of, names.joinToString()) else stringResource(R.string.port_provide_text, names.joinToString()),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            when {
                data.destination?.strategy == "app-picker" -> stringResource(R.string.port_provide_picker)
                data.destination?.strategy == "adb-only" -> stringResource(R.string.port_provide_computer, path)
                path.isNotEmpty() -> stringResource(R.string.port_provide_folder, path)
                else -> stringResource(R.string.port_provide_unknown)
            },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (path.isNotEmpty() && data.destination?.strategy != "adb-only" && ui.toProvide.any { it.state == app.gameport.core.ports.Provided.UNKNOWN }) {
            Text(stringResource(R.string.port_provide_unknown), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** What the catalog says is to be done in the port itself, before or at its first start. */
@Composable
private fun HintsCard(entry: PortEntry) {
    val language = Locale.getDefault().language
    val hints = entry.manifest.post.map { it.hint.inLanguage(language) }.filter { it.isNotBlank() }
    if (hints.isEmpty()) return
    Card(stringResource(R.string.port_hints_title)) { hints.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) } }
}

/**
 * The games the page needs, with where each stands: on this device or not, and whether the Steam account has it, the family's library
 * included, with a link to its page on Steam when it does not. A port that plays several games lists them all, each with its own button, when
 * the page is not about one of them. What the player brings (a ROM, a folder) is listed below, as it is not downloaded.
 */
@Composable
private fun GamesCard(ui: PortUi, entry: PortEntry, onGet: (String) -> Unit, onImport: (String, android.net.Uri?) -> Unit, onOpenSteam: (Int) -> Unit) {
    // The folder of a game of the player's own: chosen where it is, whatever else is in it.
    var pickFor by remember { mutableStateOf<String?>(null) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        pickFor?.let { id -> if (uri != null) onImport(id, uri) }
        pickFor = null
    }
    val data = entry.manifest.data ?: return
    val language = Locale.getDefault().language
    val steam = data.sources.filter { it.type == "steam" }
    val yours = data.sources.filter { it.type != "steam" }
    var confirm by remember { mutableStateOf<DataSource?>(null) }
    confirm?.let { source ->
        val name = source.label.inLanguage(language).ifEmpty { source.id }
        val extra = source.requires.filter { it !in ui.present }.mapNotNull { id -> data.sources.firstOrNull { it.id == id }?.label?.inLanguage(language) }
        BackdropDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.port_game_with_title, name)) },
            text = { Text(stringResource(R.string.port_game_with_text, name, extra.joinToString())) },
            confirmButton = { Button(onClick = { confirm = null; onGet(source.id) }) { Text(stringResource(R.string.port_game_with_confirm)) } },
            dismissButton = { GlassButton(onClick = { confirm = null }) { Text(stringResource(R.string.port_cancel)) } },
        )
    }
    // The page of one game shows it and what it requires; the page of a port shows all its games, or its only one.
    val listed = if (ui.focus != null) steam.filter { it.id in ui.needed } else steam
    // With several games and no focus each has its own button; elsewhere the big button of the page does it all.
    val buttons = ui.focus == null && steam.size > 1
    if (listed.isEmpty() && yours.isEmpty()) return
    Card(stringResource(R.string.port_games_title)) {
        listed.forEach { source ->
            GameRow(
                source, present = source.id in ui.present, hasUpdate = source.id in ui.update.games, voicesOnly = source.id in ui.update.voices, owned = source.appId?.let { ui.owned[it] },
                allPresent = ui.present, showButton = buttons, all = data.sources, language = language, origin = ui.origins[source.id], lacking = ui.lacking[source.id], onOpenSteam = onOpenSteam,
                onPickFolder = {
                    pickFor = source.id
                    // Without a folder picker on the device, the drop folder is the place.
                    runCatching { picker.launch(null) }.onFailure { onImport(source.id, null) }
                },
            ) {
                // A game that brings another with it is never added without the player knowing.
                if (source.requires.all { it in ui.present }) onGet(source.id) else confirm = source
            }
        }
        yours.forEach { source ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SourceChip(source.platform)
                Column {
                    Text(source.label.inLanguage(language).ifEmpty { source.id }, style = MaterialTheme.typography.bodyLarge)
                    val kind = stringResource(if (source.type == "user-file") R.string.source_file else R.string.source_folder)
                    Text(kind + if (source.required) "" else " · " + stringResource(R.string.source_optional), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            source.help.inLanguage(language).takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (steam.any { it.id !in ui.present }) {
            Text(stringResource(R.string.port_manual_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.port_manual_text, ui.dropFolder), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (data.anyOf.isNotEmpty()) Text(stringResource(R.string.port_any_of), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameRow(
    source: DataSource,
    present: Boolean,
    hasUpdate: Boolean,
    voicesOnly: Boolean,
    owned: Boolean?,
    allPresent: Set<String>,
    showButton: Boolean,
    all: List<DataSource>,
    language: String,
    origin: String?,
    lacking: app.gameport.core.ports.LackingFile?,
    onOpenSteam: (Int) -> Unit,
    onPickFolder: () -> Unit,
    onGet: () -> Unit,
) {
    val name = source.label.inLanguage(language).ifEmpty { source.id }
    // What it needs and is not on the device yet comes with it: the button says so rather than surprise.
    val needs = source.requires.filter { it !in allPresent }.mapNotNull { id -> all.firstOrNull { it.id == id }?.label?.inLanguage(language) }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        GameImage(
            art = app.gameport.core.model.Art(SteamImages.asset(source.appId ?: 0, "library_600x900.jpg"), listOfNotNull(SteamImages.asset(source.appId ?: 0, "header.jpg"))),
            contentDescription = name,
            modifier = Modifier.size(width = 56.dp, height = 84.dp).clip(RoundedCornerShape(8.dp)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            if (!present && lacking != null) {
                val other = lacking.alsoIn?.label?.inLanguage(language)
                Text(
                    stringResource(R.string.port_game_lacks, lacking.file) + if (other != null) " " + stringResource(app.gameport.core.designsystem.R.string.port_error_incomplete_also, other) else "",
                    style = MaterialTheme.typography.bodySmall, color = PortColors.Warning,
                )
            }
            if (!present) source.help.inLanguage(language).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (needs.isNotEmpty()) Text(stringResource(R.string.port_game_needs, needs.joinToString()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (present && hasUpdate) {
                    GlassChip(stringResource(if (voicesOnly) R.string.game_state_voices else R.string.game_state_update), contentColor = PortColors.Verified, accent = PortColors.Verified)
                } else if (present) {
                    GlassChip(
                        stringResource(R.string.game_state_installed), contentColor = PortColors.Verified, accent = PortColors.Verified,
                        leading = { Icon(Icons.Filled.Check, contentDescription = null, tint = PortColors.Verified, modifier = Modifier.size(16.dp)) },
                    )
                    // Where it came from: Steam, or the files of the player.
                    when (origin) {
                        "steam" -> GlassChip(stringResource(R.string.game_origin_steam), leading = { Icon(SteamIcon, contentDescription = null, modifier = Modifier.size(16.dp)) })
                        "manual" -> GlassChip(stringResource(R.string.game_origin_manual), leading = { Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) })
                        else -> Unit
                    }
                } else {
                    GlassChip(stringResource(R.string.game_state_missing))
                    // Not on the device: does the account have it? The family's library counts.
                    when (owned) {
                        true -> GlassChip(stringResource(R.string.game_owned), contentColor = PortColors.Verified, accent = PortColors.Verified)
                        false -> GlassChip(
                            stringResource(R.string.game_not_owned), contentColor = PortColors.Warning, accent = PortColors.Warning,
                            leading = { Icon(Icons.Filled.Warning, contentDescription = null, tint = PortColors.Warning, modifier = Modifier.size(16.dp)) },
                        )
                        null -> Unit
                    }
                }
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!present && showButton) GlassButton(onClick = onGet) {
                Text(if (needs.isEmpty()) stringResource(R.string.port_game_get) else stringResource(R.string.port_game_get_with, needs.joinToString()))
            }
            // Files of the player's own: the folder where they are.
            if (!present) GlassButton(onClick = onPickFolder) { Icon(Icons.Filled.FolderOpen, contentDescription = stringResource(R.string.port_pick_folder), modifier = Modifier.size(20.dp)) }
            // Not owned: the page of the game on Steam, to get it.
            if (!present && owned == false) source.appId?.let { appId ->
                GlassButton(onClick = { onOpenSteam(appId) }) { Icon(SteamIcon, contentDescription = stringResource(R.string.game_open_steam), modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

@Composable
private fun PortCards(entry: PortEntry) {
    val manifest = entry.manifest
    val language = Locale.getDefault().language
    manifest.data?.let { data ->
        data.destination?.let { destination ->
            Card(stringResource(R.string.port_where)) {
                Text(stringResource(strategyText(destination.strategy)), style = MaterialTheme.typography.bodyMedium)
                destination.path?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                data.estimatedSizeBytes?.let {
                    Text(stringResource(R.string.port_size, android.text.format.Formatter.formatFileSize(LocalContext.current, it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** What the port is, in the left column under the cover. */
@Composable
private fun AboutCard(entry: PortEntry) {
    val manifest = entry.manifest
    val language = Locale.getDefault().language
    Card(stringResource(R.string.port_about), Modifier.fillMaxWidth()) {
        Text(manifest.description.inLanguage(language), style = MaterialTheme.typography.bodyMedium)
        if (manifest.author.isNotBlank()) Text(stringResource(R.string.port_author, manifest.author), style = MaterialTheme.typography.bodySmall)
        manifest.license?.let { Text(stringResource(R.string.port_license, it), style = MaterialTheme.typography.bodySmall) }
        manifest.links.repo?.let { Text(stringResource(R.string.port_page, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        manifest.media.credit.takeIf { it.isNotEmpty() }?.let { Text(it.inLanguage(language), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** A brand of headset in its color, the models of that brand it is announced or checked for, and how sure that is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompatLine(compat: DeviceCompat, language: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BrandChip(compat.family)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (compat.models.isEmpty()) GlassChip(stringResource(R.string.models_all)) else compat.models.forEach { GlassChip(it) }
        }
        val verified = compat.level == "verified"
        Text(
            if (verified) stringResource(R.string.level_verified, compat.verifiedOn.orEmpty()) else stringResource(R.string.level_announced),
            style = MaterialTheme.typography.bodySmall,
            color = if (verified) PortColors.Verified else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        compat.note.inLanguage(language).takeIf { it.isNotEmpty() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Card(title: String, modifier: Modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp), content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.glass(RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

private fun strategyText(strategy: String): Int = when (strategy) {
    "free-folder" -> R.string.where_free_folder
    "obb-folder" -> R.string.where_obb_folder
    "root-folder" -> R.string.where_root_folder
    "app-picker" -> R.string.where_app_picker
    else -> R.string.where_adb_only
}

/** How much of the screen's height the artwork covers, as on the page of a game by default. */
private const val ARTWORK_SHARE = 0.5f
