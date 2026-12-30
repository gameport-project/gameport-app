package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.R
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.gameport.core.model.InstallError

/** The message for why an install stopped, the same wherever it is shown. */
@Composable
fun installErrorText(error: InstallError): String {
    val context = LocalContext.current
    return when (error) {
        is InstallError.NotEnoughSpace -> stringResource(
            R.string.game_error_space,
            Formatter.formatFileSize(context, error.neededBytes),
            Formatter.formatFileSize(context, error.freeBytes),
        )
        InstallError.NotSignedIn -> stringResource(R.string.game_error_signed_out)
        InstallError.Offline -> stringResource(R.string.game_error_offline)
        InstallError.AppUpdating -> stringResource(R.string.game_error_app_updating)
        InstallError.NoApk -> stringResource(R.string.game_error_no_apk)
        InstallError.UnreadableApk -> stringResource(R.string.game_error_unreadable)
        InstallError.VersionConflict -> stringResource(R.string.game_error_conflict)
        is InstallError.CopyOutOfSight -> stringResource(
            when (error.way) {
                InstallError.CopyOutOfSight.Way.KEPT -> R.string.game_error_copy_out_of_sight_kept
                InstallError.CopyOutOfSight.Way.INSTALL_AGAIN -> R.string.game_error_copy_out_of_sight_again
                InstallError.CopyOutOfSight.Way.NAME_OPTION -> R.string.game_error_copy_out_of_sight_own_name
                InstallError.CopyOutOfSight.Way.REMOVE -> R.string.game_error_copy_out_of_sight
            },
        )
        // Android 10 and earlier ask for the storage permission: there is no access to all files.
        InstallError.ExpansionStoragePermission -> stringResource(
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) R.string.game_error_expansion_storage_permission_legacy else R.string.game_error_expansion_storage_permission,
        )
        InstallError.ExpansionFiles -> stringResource(R.string.game_error_expansion_files)
        is InstallError.Other -> stringResource(R.string.game_install_failed, error.message.orEmpty())
    }
}
