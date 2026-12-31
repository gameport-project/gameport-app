package app.gameport.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.CoverThumb
import app.gameport.core.designsystem.component.StateChip
import app.gameport.core.designsystem.theme.HideRed
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.WorkCard
import app.gameport.core.model.Game
import app.gameport.core.model.pick

/** The games hidden in GamePort, each with a button to show it again. Steam's own hidden games are another matter and stay as they are. */
@Composable
internal fun HiddenSection(games: List<Game>, onShowAgain: (Int) -> Unit) {
    if (games.isEmpty()) SectionText(stringResource(R.string.settings_hidden_empty))
    games.forEach { game ->
        WorkCard(
            cover = { CoverThumb(game.capsuleArt, width = 44.dp) },
            info = { GameName(game.name) },
            actions = { PillButton(stringResource(R.string.settings_hidden_show), Icons.Outlined.Visibility, { onShowAgain(game.appId) }, Modifier) },
        )
    }
}

/** The name of a game on its line. */
@Composable
internal fun GameName(name: String) = Text(name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), maxLines = 2)

/** The games of the library confirmed as incompatible, each with why, and the switch that puts them back on the home. */
@Composable
internal fun IncompatibleSection(entries: List<SettingsViewModel.IncompatibleEntry>, showAnyway: Boolean, onShowAnywayChanged: (Boolean) -> Unit) {
    val language = LocalConfiguration.current.locales[0].language
    PlainSwitch(R.string.settings_incompatible_show_title, R.string.settings_incompatible_show_description, showAnyway, Icons.Outlined.Visibility, onShowAnywayChanged)
    if (entries.isEmpty()) SectionText(stringResource(R.string.settings_incompatible_empty))
    entries.forEach { entry ->
        WorkCard(
            cover = { CoverThumb(entry.game.capsuleArt, width = 44.dp) },
            info = {
                GameName(entry.game.name)
                entry.reason?.let { reason ->
                    // The reason runs on from its title, lighter than the name of the game, so the two are not mistaken for each other.
                    val title = reason.title.pick(language)
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)) { append(title) }
                            append(reason.separator(language))
                            append(reason.text.pick(language))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            actions = { StateChip(stringResource(R.string.help_compat_incompatible), HideRed, icon = Icons.Filled.Close) },
        )
    }
}
