package app.gameport.feature.ports

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.SourcePlatform
import app.gameport.core.catalog.sourcePlatforms
import app.gameport.core.ports.DevicePorts
import app.gameport.core.settings.UserSettings
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the window that tells of the ports shows: how many there are for this device, where their games come from, and the covers of some, already loaded. */
data class PortsNews(val count: Int, val brands: List<SourceBrand>, val covers: List<ImageBitmap>)

/** Where games come from, in the few words a small label has room for: the maker of the consoles rather than each console. */
enum class SourceBrand { NINTENDO, PLAYSTATION, XBOX, SEGA, ARCADE, PC }

internal fun brandOf(platform: String): SourceBrand? = when (platform) {
    SourcePlatform.N64, SourcePlatform.GAMECUBE, SourcePlatform.WII, SourcePlatform.SWITCH, SourcePlatform.N3DS, SourcePlatform.GBA -> SourceBrand.NINTENDO
    SourcePlatform.PS1, SourcePlatform.PS2, SourcePlatform.PS3, SourcePlatform.PS4, SourcePlatform.PS5, SourcePlatform.PSP -> SourceBrand.PLAYSTATION
    SourcePlatform.XBOX, SourcePlatform.XBOX_360 -> SourceBrand.XBOX
    SourcePlatform.DREAMCAST -> SourceBrand.SEGA
    SourcePlatform.ARCADE -> SourceBrand.ARCADE
    SourcePlatform.PC_STEAM, SourcePlatform.PC_OTHER -> SourceBrand.PC
    // One this version does not know: its id is no word for a player.
    else -> null
}

/** The brands [entries] take their games from, the most frequent first. */
internal fun brandsOf(entries: List<PortEntry>): List<SourceBrand> = entries.flatMap { entry -> entry.manifest.sourcePlatforms.mapNotNull(::brandOf).distinct() }
    .groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<SourceBrand, Int>> { it.value }.thenBy { it.key }).map { it.key }

/** The addresses of at most [most] covers, one brand after the other so that neighbours do not look alike, in the order of the list for each. */
internal fun coversOf(entries: List<PortEntry>, most: Int): List<String> {
    val byBrand = entries.filter { it.manifest.media.cover != null }
        .groupBy { it.manifest.sourcePlatforms.firstNotNullOfOrNull(::brandOf) }.values
        .map { ports -> ArrayDeque(ports.mapNotNull { it.manifest.media.cover?.url }.distinct()) }
        .sortedByDescending { it.size }
    val picked = LinkedHashSet<String>()
    while (picked.size < most && byBrand.any { it.isNotEmpty() }) byBrand.forEach { covers -> if (picked.size < most) covers.removeFirstOrNull()?.let(picked::add) }
    return picked.toList()
}

/** How much a picture has to show, from its pixels (ARGB): its colours first, then its light. A wall of pictures that are mostly black, or a mark on a plain ground, says little. */
internal fun vividness(pixels: IntArray): Double = if (pixels.isEmpty()) 0.0 else pixels.sumOf { pixel ->
    val red = pixel shr 16 and 0xFF
    val green = pixel shr 8 and 0xFF
    val blue = pixel and 0xFF
    val most = maxOf(red, green, blue)
    2.0 * (most - minOf(red, green, blue)) + most
} / pixels.size

/** The [most] most vivid of [covers], in the order they came in. */
internal fun <T> mostVivid(covers: List<T>, most: Int, vividness: (T) -> Double): List<T> {
    if (covers.size <= most) return covers
    val kept = covers.indices.sortedByDescending { vividness(covers[it]) }.take(most).toSet()
    return covers.filterIndexed { index, _ -> index in kept }
}

/** Asked for by a debug build only: the window is shown wherever the app is, and closing it is not remembered. */
@Singleton
class PortsNewsPreview @Inject constructor() {
    private val _on = MutableStateFlow(false)
    val on: StateFlow<Boolean> = _on.asStateFlow()

    fun show(value: Boolean) {
        _on.value = value
    }
}

/**
 * Tells once that there are ports. The window is made ready first, its covers loaded, and is only shown when the app says that nothing else is on screen ([onQuiet]). It is
 * remembered when it is closed: GamePort left while it is open shows it again.
 */
@HiltViewModel
class PortsNewsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ports: DevicePorts,
    private val settings: UserSettings,
    private val preview: PortsNewsPreview,
) : ViewModel() {
    private val covers = MutableStateFlow<List<ImageBitmap>?>(null)
    private val _open = MutableStateFlow(false)

    /** Whether the list has a port for this device; null until it was read. */
    val hasPorts: StateFlow<Boolean?> = ports.observeAny().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** What the window shows, once it is ready. The number follows the list. */
    val news: StateFlow<PortsNews?> = combine(ports.observe(), covers) { entries, covers ->
        if (covers == null || entries.isEmpty()) null else PortsNews(entries.size, brandsOf(entries), covers)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The window is on screen. */
    val open: StateFlow<Boolean> = _open.asStateFlow()

    /** It was not told yet. */
    val due: StateFlow<Boolean> = combine(settings.portsNewsSeen, news) { seen, news -> !seen && news != null }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private var preparing: Job? = null

    init {
        viewModelScope.launch {
            preview.on.collect { on ->
                if (on) {
                    prepare(again = true)
                    news.first { it != null }
                }
                _open.value = on
            }
        }
    }

    /** Makes the window ready, unless it was already told. Called when the account is signed in. */
    fun prepare(again: Boolean = false) {
        if (preparing != null || (settings.portsNewsSeen.value && !again)) return
        preparing = viewModelScope.launch {
            // The list there is now would be the few ports the app carries on a first launch: the newest one is waited for a moment. It goes on without the window.
            val looking = viewModelScope.launch { runCatching { ports.refresh() } }
            withTimeoutOrNull(LIST_MS) { looking.join() }
            covers.value = load(coversOf(ports.observe().first { it.isNotEmpty() }, LOOKED_AT))
        }
    }

    /** The covers that can be shown, in order: those that are on the device or come in time. */
    private suspend fun load(urls: List<String>): List<ImageBitmap> = withContext(Dispatchers.Default) {
        val loaded = ConcurrentHashMap<String, Picture>()
        // The ones the app carries are always there: they are the picture of the window without a network.
        val carried = coversOf(ports.observe().first(), Int.MAX_VALUE).filter { it.startsWith("file:") }
        withTimeoutOrNull(COVERS_MS) {
            (urls + carried).distinct().map { url ->
                launch {
                    val request = ImageRequest.Builder(context).data(url).size(COVER_WIDTH, COVER_WIDTH * 3 / 2).allowHardware(false).build()
                    val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return@launch
                    val bitmap = image.toBitmap()
                    val small = bitmap.scale(SAMPLE_WIDTH, SAMPLE_WIDTH * 3 / 2)
                    val pixels = IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) }
                    loaded[url] = Picture(bitmap.asImageBitmap(), vividness(pixels))
                }
            }.joinAll()
        }
        val wanted = urls.mapNotNull(loaded::get)
        val all = if (wanted.size >= ENOUGH_COVERS) wanted else wanted + (carried - urls.toSet()).mapNotNull(loaded::get)
        mostVivid(all, MOST_COVERS) { it.vividness }.map { it.image }
    }

    private class Picture(val image: ImageBitmap, val vividness: Double)

    /** Nothing else is on screen: the window can come. */
    fun onQuiet() {
        if (due.value) _open.value = true
    }

    /** The sign-in takes the screen: the window goes, and comes back once somebody is signed in, since it was not closed. */
    fun onSignedOut() {
        if (!preview.on.value) _open.value = false
    }

    fun onClose() {
        if (preview.on.value) return preview.show(false)
        settings.markPortsNewsSeen()
        _open.value = false
    }

    private companion object {
        const val MOST_COVERS = 24

        /** The covers are chosen among more than are shown. */
        const val LOOKED_AT = 60
        const val SAMPLE_WIDTH = 12
        const val ENOUGH_COVERS = 12
        const val COVER_WIDTH = 320
        const val LIST_MS = 6_000L
        const val COVERS_MS = 6_000L
    }
}
