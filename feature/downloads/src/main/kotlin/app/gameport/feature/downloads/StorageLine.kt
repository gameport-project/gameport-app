package app.gameport.feature.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Shapes

/** What the installed games take on the device: the bytes of each, by app id, and what is left free. */
data class Storage(val games: Map<Int, Long> = emptyMap(), val freeBytes: Long = 0L) {
    val usedBytes: Long get() = games.values.sum()
}

/** The share of the room taken by the games against what is free, as a bar, and both in words. */
@Composable
internal fun StorageLine(storage: Storage, size: (Long) -> String) {
    val all = storage.usedBytes + storage.freeBytes
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(10.dp).clip(Shapes.Pill).background(Color.White.copy(alpha = 0.18f))) {
            Box(Modifier.fillMaxWidth(if (all > 0) storage.usedBytes.toFloat() / all else 0f).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
        }
        Quiet(stringResource(R.string.downloads_storage, size(storage.usedBytes), size(storage.freeBytes)))
    }
}
