package app.gameport.feature.store

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.HideRed
import app.gameport.core.designsystem.theme.InkMuted
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.AndroidApp

/** What people think: the share of positive reviews in the colour of the verdict and their count, in a clear pill like the labels. */
@Composable
internal fun Rating(app: AndroidApp, modifier: Modifier = Modifier, small: Boolean = false, showCount: Boolean = true) {
    val percent = app.reviewPercent ?: return
    val colour = when {
        percent >= 80 -> OkGreen
        percent >= 60 -> CompatOrange
        else -> HideRed
    }
    Row(
        modifier.clip(Shapes.Pill).background(colour.copy(alpha = 0.12f)).border(1.dp, colour.copy(alpha = 0.65f), Shapes.Pill)
            .padding(horizontal = if (small) 9.dp else 12.dp, vertical = if (small) 3.dp else 5.dp),
        horizontalArrangement = Arrangement.spacedBy(if (small) 5.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.ThumbUp, contentDescription = null, tint = colour, modifier = Modifier.size(if (small) 13.dp else 16.dp))
        Text(if (small) "$percent %" else stringResource(R.string.storegame_positive, percent), style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge, color = colour, fontWeight = FontWeight.Bold)
        if (showCount) app.reviewCount?.let { Text(stringResource(R.string.storegame_reviews_count, it), style = MaterialTheme.typography.labelSmall, color = InkMuted) }
        if (!small) app.metacritic?.let { Text(stringResource(R.string.storegame_metacritic, it), style = MaterialTheme.typography.labelSmall, color = InkMuted) }
    }
}
