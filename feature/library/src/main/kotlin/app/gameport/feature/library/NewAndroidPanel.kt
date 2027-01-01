package app.gameport.feature.library

import app.gameport.core.designsystem.component.coverRing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.SectionLink
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.NewRailSize
import app.gameport.core.model.StorePrice

/** The new Android versions as a column of banners at the right of the home, which scrolls on its own. */
@Composable
internal fun NewAndroidPanel(apps: List<AndroidApp>, prices: Map<Int, StorePrice>, onHighlight: (AndroidApp?) -> Unit, onSeeAll: () -> Unit, onClick: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.glass(Shapes.Window)) {
        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.library_row_new_android), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            SectionLink(stringResource(R.string.library_see_all), onSeeAll, iconOnly = true)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val width: Dp = maxWidth - INSET * 2
            LazyColumn(contentPadding = PaddingValues(INSET), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(apps, key = { it.appid }) { app -> Banner(app, prices[app.appid], width, width / HEADER_PROPORTION, NewRailSize.COMPACT, onHighlight, onClick, Modifier.coverRing(zoom = PANEL_ZOOM)) }
            }
        }
    }
}

/** Under this width of the window, the column would leave the games too little room. */
internal val SIDE_PANEL_FROM = 840.dp

/** Between the rows of games and the column. */
internal val SIDE_PANEL_GAP = 18.dp

/** A quarter of the window, within what a banner and its name can take. */
internal fun sidePanelWidth(window: Dp): Dp = (window * 0.26f).coerceIn(240.dp, 340.dp)

/** The proportions of the header picture Steam publishes for every app. */
private const val HEADER_PROPORTION = 2.14f

private val INSET = 12.dp

/** Less than a cover grows: the banners are wide, and the edge of the card is close. */
private const val PANEL_ZOOM = 1.01f
