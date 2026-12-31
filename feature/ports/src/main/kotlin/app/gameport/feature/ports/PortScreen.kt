package app.gameport.feature.ports

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.BackButton
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.shell.HeaderBack
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.install.ExpansionStorageAccess
import app.gameport.core.install.SharedStorageAccess
import app.gameport.core.model.AuthState

/** One port, on the same skeleton as the page of a game: its artwork fading into the backdrop, its cover, what it is, what to do, then the rest. */
@Composable
fun PortScreen(onBack: () -> Unit, viewModel: PortViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val shell: PortShellViewModel = hiltViewModel()
    val auth by shell.authState.collectAsStateWithLifecycle()
    val signedIn = auth is AuthState.SignedIn
    val gameLanguage by viewModel.gameLanguage.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onShown()
        onPauseOrDispose { }
    }
    if (signedIn) HeaderBack(onBack)
    val context = LocalContext.current
    val actions = PortPageActions(
        onInstall = viewModel::onInstall,
        onCancel = viewModel::onCancel,
        onReopenConfirmation = viewModel::onReopenConfirmation,
        onRetry = viewModel::onRetry,
        onDismissError = viewModel::onDismissError,
        onUninstall = viewModel::onUninstall,
        onUpdate = viewModel::onUpdate,
        onSignIn = viewModel::onSignIn,
        onAllowFiles = { context.allowFiles() },
        onPlay = { viewModel.launchIntent()?.let { runCatching { context.startActivity(it) }.onFailure { if (it !is ActivityNotFoundException) throw it } } },
        onGameLanguage = viewModel::onGameLanguage,
        onOpenRepository = { context.openUrl(it) },
        onGetGame = viewModel::onGetGame,
        onImportFolder = viewModel::onImportFolder,
        onOpenSteam = { appId -> context.openUrl("https://store.steampowered.com/app/$appId") },
    )
    // In a Scaffold, as the other pages: that is what gives the text the colors of the application.
    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val entry = ui.entry
            if (entry == null) {
                if (ui.loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                PortPage(ui, entry, gameLanguage, actions, signedIn)
            }
            // A guest has no header to go back with: the arrow is over the page, and stays there when the page scrolls.
            if (!signedIn) BackButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(horizontal = Dimens.PageSideCompact, vertical = Dimens.PageTop).focusRing(Shapes.Pill))
        }
    }
}

/** What the page of a port can ask for. */
internal class PortPageActions(
    val onInstall: () -> Unit,
    val onCancel: () -> Unit,
    val onReopenConfirmation: () -> Unit,
    val onRetry: () -> Unit,
    val onDismissError: () -> Unit,
    val onUninstall: () -> Unit,
    val onUpdate: () -> Unit,
    val onSignIn: () -> Unit,
    val onAllowFiles: () -> Unit,
    val onPlay: () -> Unit,
    val onGameLanguage: (String) -> Unit,
    val onOpenRepository: (String) -> Unit,
    val onGetGame: (String) -> Unit,
    val onImportFolder: (String, Uri?) -> Unit,
    val onOpenSteam: (Int) -> Unit,
)

private fun Context.openUrl(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun Context.allowFiles() {
    if (SharedStorageAccess.usesPermission()) ExpansionStorageAccess.openSettings(this)
    else runCatching { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
