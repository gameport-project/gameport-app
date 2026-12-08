package app.gameport.feature.ports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.MediaFile
import app.gameport.core.catalog.StoreItem
import app.gameport.core.catalog.inLanguage
import app.gameport.core.model.SteamImages
import java.util.Locale
import app.gameport.core.catalog.sourcePlatforms
import app.gameport.core.designsystem.GameImage
import app.gameport.core.designsystem.ReadyBadge
import app.gameport.core.designsystem.GlassChip
import app.gameport.core.designsystem.glass

/** The catalog carries its pictures, which are read from the app's own files. */
internal fun MediaFile.url(): String = "file:///android_asset/catalog/$path"

/**
 * A port in the store: its cover, the same portrait shape as every cover of the library, with where its files come from on it. The name is
 * on the cover itself.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PortCover(item: StoreItem, installed: Boolean, ready: Boolean, onOpen: () -> Unit) {
    val entry = item.entry
    val game = item.game
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape).glass(shape).clickable(onClick = onOpen)) {
        if (game != null) {
            // One game of a port with several: the capsule of the game itself, and the port it is played with.
            GameImage(
                art = app.gameport.core.model.Art(SteamImages.asset(game.appId, "library_600x900.jpg"), listOfNotNull(SteamImages.asset(game.appId, "header.jpg"))),
                contentDescription = game.name.inLanguage(Locale.getDefault().language),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            entry.manifest.media.cover?.let { GameImage(art = app.gameport.core.model.Art(it.url()), contentDescription = entry.manifest.name, modifier = Modifier.fillMaxSize()) }
        }
        // Where the files come from, at the top: the name is at the bottom of the cover, and the two never meet.
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().aspectRatio(5f)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent))),
        )
        FlowRow(
            Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 8.dp, end = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (game != null) CoverTag(stringResource(platformName(game.platform)), sourceColor(game.platform)) else entry.manifest.sourcePlatforms.forEach { CoverTag(stringResource(platformName(it)), sourceColor(it)) }
            if (game != null) CoverTag(stringResource(R.string.game_via, entry.manifest.name))
        }
        // The size of the marks on the covers of the games, and one mark only: it can be played. A port installed without its game says nothing.
        if (ready) ReadyBadge(Modifier.align(Alignment.TopEnd).padding(8.dp), size = 18.dp)
    }
}
