package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.gameport.core.model.AppMedia
import app.gameport.core.model.Art
import app.gameport.core.model.MediaTrailer

/** One thing to look at on the page of a game: a trailer or a screenshot. */
private sealed interface MediaItem {
    data class Trailer(val trailer: MediaTrailer) : MediaItem

    data class Shot(val path: String) : MediaItem

    /** A picture that is not from Steam, at its own address. */
    data class Picture(val url: String) : MediaItem

    /** A video on another site, by its picture when it has one (else blank): it is opened where it is, at [url]. */
    data class Link(val thumbnail: String, val url: String) : MediaItem
}

/** The trailers, then the screenshots, as thumbnails in a row. A click opens the viewer on the one chosen. */
@Composable
fun MediaGallery(appId: Int, media: AppMedia) {
    val items = remember(media) { mediaItems(media) }
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(items) { index, item -> MediaTile(appId, media, item, Modifier.size(width = 224.dp, height = 126.dp)) { open = index } }
    }
    open?.let { start -> MediaViewer(appId, media, items, start, onClose = { open = null }) }
}

/** One thumbnail, with the play mark on a trailer. */
@Composable
private fun MediaTile(appId: Int, media: AppMedia?, item: MediaItem, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.focusRing(shape).clip(shape).clickable(onClick = onClick)) {
        when (item) {
            is MediaItem.Trailer -> {
                GameImage(art = Art(item.trailer.thumbnail), contentDescription = stringResource(R.string.storemedia_trailer), modifier = Modifier.fillMaxSize())
                Box(Modifier.align(Alignment.Center).size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
            is MediaItem.Shot -> GameImage(art = Art(media!!.screenshotThumbnail(appId, item.path)), contentDescription = null, modifier = Modifier.fillMaxSize())
            is MediaItem.Link -> {
                VideoPicture(item, ContentScale.Crop)
                Box(Modifier.align(Alignment.Center).size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.storemedia_trailer), tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
            // Whole on a dark tile: these pictures have shapes of their own.
            is MediaItem.Picture -> GameImage(art = Art(item.url), contentDescription = null, modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentScale = ContentScale.Fit)
        }
    }
}

/** The first pictures and trailers in a short column, to stand beside a cover as tall as the three of them; each opens the same viewer as [MediaGallery]. */
@Composable
fun MediaThumbs(appId: Int, media: AppMedia, modifier: Modifier = Modifier) {
    val items = remember(media) { mediaItems(media) }
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    Column(modifier.width(MediaThumbWidth), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.take(THUMBS).forEachIndexed { index, item -> MediaTile(appId, media, item, Modifier.fillMaxWidth().height(THUMB_HEIGHT)) { open = index } }
    }
    open?.let { start -> MediaViewer(appId, media, items, start) { open = null } }
}

/**
 * [MediaThumbs] for what is not from Steam, by its addresses: the [videos] first (their picture, then where they are), then the pictures. A video is opened where it is,
 * a picture in the viewer. When there are more than the column holds, the last one says how many and opens the viewer, which goes through all of them.
 */
@Composable
fun PictureThumbs(urls: List<String>, modifier: Modifier = Modifier, videos: List<Pair<String, String>> = emptyList()) {
    val items = remember(urls, videos) { videos.map { MediaItem.Link(it.first, it.second) } + urls.map { MediaItem.Picture(it) } }
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    val browser = LocalUriHandler.current
    val hidden = items.size - THUMBS
    Column(modifier.width(MediaThumbWidth), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.take(THUMBS).forEachIndexed { index, item ->
            val more = hidden > 0 && index == THUMBS - 1
            val tile = Modifier.fillMaxWidth().height(THUMB_HEIGHT)
            Box {
                MediaTile(0, null, item, tile) {
                    if (item is MediaItem.Link && !more) browser.tryOpen(item.url) else open = index
                }
                if (more) {
                    Box(Modifier.matchParentSize().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                        Text("+${hidden + 1}", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
    open?.let { start -> MediaViewer(0, null, items, start) { open = null } }
}

/** A device with nothing to open an address with stays on the page. */
private fun UriHandler.tryOpen(url: String) {
    runCatching { openUri(url) }
}

/** The picture of a video, or a dark tile for one that has none. */
@Composable
private fun VideoPicture(item: MediaItem.Link, contentScale: ContentScale) {
    val modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
    if (item.thumbnail.isEmpty()) Box(modifier) else GameImage(art = Art(item.thumbnail), contentDescription = null, modifier = modifier, contentScale = contentScale)
}

private fun mediaItems(media: AppMedia): List<MediaItem> = media.t.map { MediaItem.Trailer(it) } + media.s.map { MediaItem.Shot(it) }

/** The width of the column of [MediaThumbs]. */
val MediaThumbWidth = 115.dp
private val THUMB_HEIGHT = 64.dp
private const val THUMBS = 3
private val VIEWER_BUTTON = 48.dp

/** The picture or the trailer on the whole screen, with the arrows to go from one to the next. */
@Composable
private fun MediaViewer(appId: Int, media: AppMedia?, items: List<MediaItem>, start: Int, onClose: () -> Unit) {
    var index by remember { mutableIntStateOf(start.coerceIn(0, items.lastIndex)) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            when (val item = items[index]) {
                is MediaItem.Shot -> GameImage(
                    art = Art(media!!.screenshotFull(appId, item.path), listOf(media.screenshotThumbnail(appId, item.path))),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
                is MediaItem.Trailer -> TrailerPlayer(item.trailer, Modifier.fillMaxSize())
                is MediaItem.Picture -> GameImage(art = Art(item.url), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                is MediaItem.Link -> {
                    val browser = LocalUriHandler.current
                    VideoPicture(item, ContentScale.Fit)
                    GlassIconButton(onClick = { browser.tryOpen(item.url) }, modifier = Modifier.align(Alignment.Center).size(VIEWER_BUTTON * 1.5f)) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.storemedia_trailer), tint = Color.White)
                    }
                }
            }
            Row(Modifier.align(Alignment.TopEnd).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                // The sound of the trailers: one button, whose icon says what a click does, the same on the store's page and on a game's.
                if (items[index] is MediaItem.Trailer) {
                    val context = LocalContext.current
                    val muted = TrailerSound.isMuted(context)
                    GlassIconButton(onClick = { TrailerSound.toggle(context) }, modifier = Modifier.size(VIEWER_BUTTON)) {
                        Icon(
                            if (muted) Icons.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = stringResource(if (muted) R.string.storemedia_unmute else R.string.storemedia_mute),
                            tint = Color.White,
                        )
                    }
                }
                GlassIconButton(onClick = onClose, modifier = Modifier.size(VIEWER_BUTTON)) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.storemedia_close), tint = Color.White)
                }
            }
            if (items.size > 1) {
                Row(Modifier.align(Alignment.BottomCenter).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(onClick = { index = (index - 1 + items.size) % items.size }, modifier = Modifier.size(VIEWER_BUTTON)) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = stringResource(R.string.storemedia_previous), tint = Color.White)
                    }
                    val kind = stringResource(if (items[index] is MediaItem.Trailer) R.string.storemedia_trailer else R.string.storemedia_screenshot)
                    val place = "${index + 1} / ${items.size}"
                    Text(if (items[index] is MediaItem.Picture || items[index] is MediaItem.Link) place else "$kind \u00b7 $place", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    GlassIconButton(onClick = { index = (index + 1) % items.size }, modifier = Modifier.size(VIEWER_BUTTON)) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = stringResource(R.string.storemedia_next), tint = Color.White)
                    }
                }
            }
        }
    }
}

/**
 * Plays the trailer with Media3's player: its stream first (the picture and the sound, which Steam keeps as two renditions), then the short loop if the stream cannot be played.
 * Each trailer has its own player, made when it is shown and released when it goes: the arrow to the next one starts it from nothing instead of handing a second address to a player
 * that was still busy with the first. The sound follows [TrailerSound]; it stops when the page leaves the screen (another app, a game).
 */
@Composable
private fun TrailerPlayer(trailer: MediaTrailer, modifier: Modifier) {
    val context = LocalContext.current
    val sources = remember(trailer) { trailer.sources }
    var source by remember(trailer) { mutableIntStateOf(0) }
    var failed by remember(trailer) { mutableStateOf(sources.isEmpty()) }
    if (failed) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.storemedia_unplayable), color = Color.White, modifier = Modifier.fillMaxWidth().padding(32.dp))
        }
        return
    }
    val player = remember(trailer) {
        ExoPlayer.Builder(context)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .build()
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (source < sources.lastIndex) source++ else failed = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, source) {
        player.setMediaItem(androidx.media3.common.MediaItem.fromUri(sources[source]))
        player.prepare()
        player.playWhenReady = true
    }
    val muted = TrailerSound.isMuted(context)
    LaunchedEffect(player, muted) { player.volume = if (muted) 0f else 1f }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) player.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    AndroidView(
        modifier = modifier,
        factory = { PlayerView(it) },
        update = { view -> view.player = player },
        onRelease = { it.player = null },
    )
}
