package app.gameport.feature.game

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.icon.CompatGlyph
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.component.NoticeLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.icon.Glyph
import app.gameport.core.model.ControllerAnswer

/** What the card that asks about the controls does with the player's choice, and whether it is shown. */
data class ControllerFeedbackAsk(
    val visible: Boolean = false,
    val onAnswer: (ControllerAnswer) -> Unit = {},
    val onLater: () -> Unit = {},
)

private val FeedbackGreen = Color(0xFF66BB6A)
private val FeedbackOrange = Color(0xFFFFB74D)
private val FeedbackRed = Color(0xFFE57373)

/** The colour and the mark of an answer: the ones of the games' labels, the same everywhere the answers are given. */
internal fun ControllerAnswer.tint(): Color = when (this) {
    ControllerAnswer.WORKS -> FeedbackGreen
    ControllerAnswer.PARTIAL -> FeedbackOrange
    ControllerAnswer.FAILS -> FeedbackRed
}

internal fun ControllerAnswer.glyph(): Glyph = when (this) {
    ControllerAnswer.WORKS -> Glyph.CHECK
    ControllerAnswer.PARTIAL -> Glyph.EXCLAMATION
    ControllerAnswer.FAILS -> Glyph.CROSS
}

@Composable
internal fun ControllerAnswer.label(): String = stringResource(
    when (this) {
        ControllerAnswer.WORKS -> R.string.controllers_feedback_yes
        ControllerAnswer.PARTIAL -> R.string.controllers_feedback_some
        ControllerAnswer.FAILS -> R.string.controllers_feedback_no
    },
)

/**
 * The message on a game's page that asks, after a run with the player's own mapping, whether the controls worked. It is a line of the page, not a window and not a
 * notification: it goes by itself once answered, and comes back only when the mapping changes (or after the next run, when "later" was chosen).
 */
@Composable
internal fun controllerFeedbackLine(ask: ControllerFeedbackAsk): NoticeLine = NoticeLine(
    title = stringResource(R.string.controllers_feedback_card_title),
    text = stringResource(R.string.controllers_feedback_card_body),
    actions = lineActions(ownLine = true) {
        ControllerAnswer.entries.forEach { answer ->
            GlassButton(onClick = { ask.onAnswer(answer) }, modifier = Modifier.height(Dimens.Control), contentPadding = PaddingValues(horizontal = 16.dp)) {
                CompatGlyph(answer.glyph(), answer.tint(), height = 14.dp)
                Spacer(Modifier.width(8.dp))
                Text(answer.label(), maxLines = 1)
            }
        }
        PillButton(stringResource(R.string.controllers_feedback_later), Icons.Filled.Schedule, ask.onLater)
    },
)
