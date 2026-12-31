package app.gameport.feature.game

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.MediaGallery
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.model.AppMedia

/** The screenshots and trailers of the game, which open the viewer. */
@Composable
internal fun MediaSection(appId: Int, media: AppMedia) {
    GlassCard(Modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.game_media_title), icon = Icons.Filled.PhotoLibrary)
        MediaGallery(appId, media)
    }
}
