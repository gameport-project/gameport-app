package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.R
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.designsystem.theme.InkOnLight
import app.gameport.core.designsystem.theme.MintGreen
import app.gameport.core.designsystem.theme.Shapes

/** Where the game of a cover stands on this device, told at the foot of the cover. */
sealed interface CoverState {
    data object Installed : CoverState
    data object NotInstalled : CoverState
    data object Update : CoverState
    data object Patch : CoverState
    data object Incompatible : CoverState

    /** Being downloaded, [percent] of it done. */
    data class Downloading(val percent: Int) : CoverState
}

private val MarkFill = Color(0xC7101018)
private val HeartPink = Color(0xFFFF6FB5)
private val MarkShape = RoundedCornerShape(7.dp)

/** A small dark square that holds one mark over a picture. */
@Composable
private fun SquareMark(icon: ImageVector, label: String, tint: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(22.dp).clip(MarkShape).background(MarkFill), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(14.dp))
    }
}

/** The heart of a starred game, at the upper left of its cover. */
@Composable
fun HeartMark(modifier: Modifier = Modifier) = SquareMark(Icons.Filled.Favorite, stringResource(R.string.cover_favorite), HeartPink, modifier)

/** A word with its icon, on a filled pill. */
@Composable
private fun WordMark(icon: ImageVector, text: String, fill: Color, ink: Color) {
    Row(
        Modifier.height(22.dp).clip(Shapes.Pill).background(fill).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
        Text(text, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = ink, maxLines = 1, softWrap = false)
    }
}

@Composable
fun CoverStateMark(state: CoverState, modifier: Modifier = Modifier) {
    Box(modifier) {
        when (state) {
            CoverState.Installed -> SquareMark(Icons.Filled.Check, stringResource(R.string.cover_installed), MintGreen)
            CoverState.NotInstalled -> SquareMark(Icons.Outlined.Cloud, stringResource(R.string.cover_not_installed), Color.White)
            CoverState.Update -> WordMark(Icons.Outlined.FileDownload, stringResource(R.string.cover_update), Color(0xFFF1F2F6), InkOnLight)
            CoverState.Patch -> WordMark(Icons.Filled.Build, stringResource(R.string.cover_patch), CompatOrange, InkOnLight)
            CoverState.Incompatible -> WordMark(Icons.Filled.Close, stringResource(R.string.cover_incompatible), DangerRed, Color.White)
            is CoverState.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                WordMark(Icons.Outlined.FileDownload, "${state.percent} %", Color(0xFFF1F2F6), InkOnLight)
                Box(Modifier.fillMaxWidth().height(4.dp).clip(Shapes.Pill).background(MarkFill)) {
                    Box(Modifier.fillMaxWidth((state.percent / 100f).coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
                }
            }
        }
    }
}
