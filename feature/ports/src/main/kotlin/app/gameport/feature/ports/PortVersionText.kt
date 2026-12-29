package app.gameport.feature.ports

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/** The version of the installed app of a port, and the newer one next to it. What is not known is not said. */
@Composable
fun PortVersionText(installed: String?, available: String?) {
    val text = listOfNotNull(
        installed?.let { stringResource(R.string.port_version, it) },
        available?.let { stringResource(R.string.port_version_available, it) },
    ).joinToString(" · ")
    if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
