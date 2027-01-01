package app.gameport.core.designsystem.component.card

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.R
import app.gameport.core.designsystem.component.mark
import app.gameport.core.model.CompatLevel

/** What the players of this kind of device say of a game, as a line of a card; says so when nobody did. */
@Composable
fun verdictLine(level: CompatLevel?, deviceKind: String): CardLine {
    if (level == null) return CardLine(stringResource(R.string.card_no_reports), LineIcon.Vector(Icons.Filled.QuestionMark), CardColors.Neutral)
    val words = when (level) {
        CompatLevel.WORKS -> when (deviceKind) {
            "quest" -> stringResource(R.string.card_works_on, "Quest")
            "pico" -> stringResource(R.string.card_works_on, "Pico")
            else -> stringResource(R.string.card_works_here)
        }
        CompatLevel.OFFLINE_ONLY -> stringResource(R.string.card_offline)
        CompatLevel.MIXED -> stringResource(R.string.card_mixed_reports)
        CompatLevel.FAILS -> stringResource(R.string.card_does_not_work)
    }
    return CardLine(words, LineIcon.Verdict(mark(level).second), cardVerdictColor(level))
}
