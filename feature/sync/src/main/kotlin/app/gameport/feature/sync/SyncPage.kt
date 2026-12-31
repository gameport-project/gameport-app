package app.gameport.feature.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.theme.Dimens

/** A question in front of a launching game: its title, the game, why it is asked, then the answers. Centred, and scrolling when the window is too short for it. */
@Composable
internal fun SyncPage(title: String, gameName: String, explanation: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxSize(), color = Color.Transparent) {
        BoxWithConstraints {
            Column(
                Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                    .padding(horizontal = if (windowSize().compact) Dimens.PageSideCompact else Dimens.PageSide, vertical = Dimens.PageTop),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Text(gameName, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(explanation, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 760.dp))
                content()
            }
        }
    }
}
