package app.gameport.feature.ports

import app.gameport.core.designsystem.component.card.platformName
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Vrpano
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.Compatibility
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.sourcePlatforms
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.WarnAmber

/** The labels under the title: the kind of port, how finished it is, what is known of it on headsets (opens what players say) and its project. */
@Composable
internal fun PortPills(ui: PortUi, entry: PortEntry, gamePage: Boolean, onPlayers: () -> Unit, onRepository: (String) -> Unit) {
    val manifest = entry.manifest
    // The pills stay as tall as they are drawn, in one line with the labels that cannot be tapped.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        // On the page of a game, the port it is played with.
        if (gamePage) Pill(stringResource(R.string.game_via, manifest.name))
        Pill(stringResource(categoryName(manifest.category)))
        Pill(stringResource(statusName(manifest.status)), if (manifest.status == RELEASED) OkGreen else WarnAmber, outlined = true)
        // Where the files come from, in the color of the brand.
        manifest.sourcePlatforms.forEach { Pill(platformName(it), sourceColor(it)) }
        if (ui.preRelease) Pill(stringResource(R.string.port_pre_release), WarnAmber, outlined = true)
        val (words, colour) = when (entry.compatibility) {
            Compatibility.VERIFIED -> stringResource(R.string.compat_verified) to OkGreen
            Compatibility.MODEL_NOT_LISTED -> stringResource(R.string.compat_model_not_listed) to CompatOrange
            Compatibility.OTHER_FAMILY -> announcedFor(entry) to CompatOrange
            else -> announcedFor(entry) to WarnAmber
        }
        Pill(words, colour, leading = Icons.Outlined.Vrpano, outlined = true, onClick = onPlayers)
        manifest.links.repo?.let { repo -> Pill(stringResource(R.string.port_github), leading = GithubIcon) { onRepository(repo) } }
    }
}

@Composable
private fun announcedFor(entry: PortEntry): String {
    val names = entry.manifest.compat.map { stringResource(brandName(it.family)) }.distinct()
    if (names.isEmpty()) return stringResource(R.string.compat_announced)
    val list = if (names.size == 1) names[0] else names.dropLast(1).joinToString() + " " + stringResource(R.string.port_and) + " " + names.last()
    return stringResource(R.string.port_announced_for, list)
}

@Composable
private fun Pill(label: String, colour: Color? = null, leading: ImageVector? = null, outlined: Boolean = false, onClick: (() -> Unit)? = null) {
    val ink = colour ?: Color.White
    GlassChip(
        label,
        onClick = onClick,
        contentColor = ink,
        accent = colour,
        outlined = outlined,
        verticalPadding = 5.dp,
        textStyle = MaterialTheme.typography.labelMedium,
        leading = leading?.let { { Icon(it, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp)) } },
        trailing = onClick?.let { { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp)) } },
    )
}
