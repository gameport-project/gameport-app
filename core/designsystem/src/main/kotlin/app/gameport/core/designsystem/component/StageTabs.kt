package app.gameport.core.designsystem.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.R
import app.gameport.core.model.InstallStage

/** The steps of the install of a game, as [StepTabs]. */
@Composable
fun StageTabs(stage: InstallStage, modifier: Modifier = Modifier, failed: Boolean = false) {
    StepTabs(
        listOf(
            Step(stringResource(R.string.install_step_download), Icons.Filled.FileDownload),
            Step(stringResource(R.string.install_step_patch), Icons.Filled.Build),
            Step(stringResource(R.string.install_step_install), Icons.Filled.InstallMobile),
            Step(stringResource(R.string.install_step_finish), Icons.Filled.AutoAwesome),
        ),
        stage.ordinal,
        modifier,
        failed = failed,
    )
}
