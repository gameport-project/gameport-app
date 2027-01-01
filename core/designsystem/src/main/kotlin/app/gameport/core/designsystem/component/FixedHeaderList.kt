package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.pageSide

/** A list page: [header] (search, filters, tabs and count) stays in place, and only [content] under it scrolls. */
@Composable
fun FixedHeaderList(header: @Composable () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val side = pageSide(LocalConfiguration.current.screenWidthDp.dp)
    Column(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().padding(start = side, end = side, top = Dimens.PageTop, bottom = 2.dp)) { header() }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

/** What a list under a fixed header keeps above its first line, room for the ring of a focused card. */
val UNDER_HEADER = 8.dp
