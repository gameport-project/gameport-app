package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.R
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.InstallStage

/** The steps of an install as tabs sharing the width: the current one filled, the earlier ones ticked, the next ones faded. */
@Composable
fun StageTabs(stage: InstallStage, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        InstallStage.entries.forEach { entry ->
            val current = entry == stage
            val done = entry.ordinal < stage.ordinal
            val color = when {
                current -> MaterialTheme.colorScheme.onPrimary
                done -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val (icon, label) = when (entry) {
                InstallStage.DOWNLOAD -> Icons.Filled.FileDownload to R.string.install_step_download
                InstallStage.PATCH -> Icons.Filled.Build to R.string.install_step_patch
                InstallStage.INSTALL -> Icons.Filled.InstallMobile to R.string.install_step_install
                InstallStage.FINISH -> Icons.Filled.AutoAwesome to R.string.install_step_finish
            }
            Box(
                Modifier.weight(1f).heightIn(min = 32.dp).clip(Shapes.Pill)
                    .background(if (current) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.07f)),
                Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (done) Icons.Filled.Check else icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
                }
            }
        }
    }
}
