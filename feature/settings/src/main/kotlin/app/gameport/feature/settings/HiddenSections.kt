package app.gameport.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.CoverThumb
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.WorkCard
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.Game
import app.gameport.core.model.pick

/** The games hidden in GamePort, each with a button to show it again. Steam's own hidden games are another matter and stay as they are. */
@Composable
internal fun HiddenSection(games: List<Game>, onShowAgain: (Int) -> Unit) {
    SectionText(stringResource(R.string.settings_hidden_description))
    if (games.isEmpty()) SectionText(stringResource(R.string.settings_hidden_empty))
    games.forEach { game ->
        WorkCard(
            cover = { CoverThumb(game.capsuleArt) },
            info = { Text(game.name, style = MaterialTheme.typography.titleMedium, maxLines = 2) },
            actions = { PillButton(stringResource(R.string.settings_hidden_show), Icons.Filled.Visibility, { onShowAgain(game.appId) }, Modifier.focusRing(Shapes.Pill)) },
        )
    }
}

/** The games of the library confirmed as incompatible, each with why, and the switch that puts them back on the home. */
@Composable
internal fun IncompatibleSection(entries: List<SettingsViewModel.IncompatibleEntry>, showAnyway: Boolean, onShowAnywayChanged: (Boolean) -> Unit) {
    val language = LocalConfiguration.current.locales[0].language
    SectionText(stringResource(R.string.settings_incompatible_description))
    PlainSwitch(R.string.settings_incompatible_show_title, R.string.settings_incompatible_show_description, showAnyway, onShowAnywayChanged)
    if (entries.isEmpty()) SectionText(stringResource(R.string.settings_incompatible_empty))
    entries.forEach { entry ->
        WorkCard(
            cover = { CoverThumb(entry.game.capsuleArt, width = 62.dp) },
            info = {
                Text(entry.game.name, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                entry.reason?.let { reason ->
                    // The reason runs on from its title, lighter than the name of the game, so the two are not mistaken for each other.
                    val title = reason.title.pick(language)
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append(title) }
                            append(reason.separator(language))
                            append(reason.text.pick(language))
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }
}
