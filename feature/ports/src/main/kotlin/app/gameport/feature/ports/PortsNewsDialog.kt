package app.gameport.feature.ports

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.layout.LocalAppWindowHeightPx
import app.gameport.core.designsystem.layout.dialogMaxHeight

/**
 * The window that tells, once, that there are ports: a wall of their covers that fades into the background of the player, a title, one sentence and a few labels. The wall is above
 * the words, or beside them in a low window such as a phone held sideways, where they would not all fit under it.
 */
@Composable
fun PortsNewsDialog(news: PortsNews, onOpenPorts: () -> Unit, onClose: () -> Unit) {
    val density = LocalDensity.current
    val height = with(density) { LocalAppWindowHeightPx.current.toDp() }
    val width = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val beside = height < LOW && width >= 600.dp
    BackdropDialog(
        // Closed by its buttons only, as the other news.
        onDismissRequest = {},
        wide = true,
        maxWidth = if (beside) 860.dp else 720.dp,
        maxHeight = dialogMaxHeight(0.86f),
        padding = 0.dp,
        text = {
            if (beside) Row(Modifier.fillMaxWidth().height(height * 0.84f)) {
                CoverWall(news.covers, sideways = true, Modifier.weight(0.4f).fillMaxHeight())
                Column(Modifier.weight(0.6f).fillMaxHeight().padding(top = 16.dp)) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) { Words(news, MaterialTheme.typography.headlineSmall) }
                    Buttons(onOpenPorts, onClose, Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp))
                }
            } else Column(Modifier.fillMaxWidth()) {
                // The pictures take what the words leave.
                CoverWall(news.covers, sideways = false, Modifier.fillMaxWidth().height((height - WORDS).coerceIn(90.dp, 330.dp)))
                Words(news, if (width < 480.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge)
            }
        },
        confirmButton = if (beside) null else ({ Buttons(onOpenPorts, onClose, Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) }),
    )
}

@Composable
private fun Words(news: PortsNews, title: TextStyle) = Column(
    Modifier.fillMaxWidth().padding(horizontal = 24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Text(stringResource(R.string.ports_news_title), style = title, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
    Text(
        stringResource(R.string.ports_news_text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = 540.dp),
    )
    Labels(Modifier.padding(top = 2.dp)) {
        Label(pluralStringResource(R.plurals.ports_news_count, news.count, news.count), Icons.Filled.Extension)
        Label(stringResource(R.string.ports_news_files), Icons.Filled.FolderOff)
    }
    Labels(Modifier.padding(bottom = 8.dp)) {
        news.brands.forEach { brand -> GlassChip(stringResource(brand.label()), accent = brand.color(), contentColor = lerp(brand.color(), Color.White, 0.55f), textStyle = MaterialTheme.typography.labelMedium, verticalPadding = 4.dp) }
    }
}

@Composable
private fun Buttons(onOpenPorts: () -> Unit, onClose: () -> Unit, modifier: Modifier) = Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    val label = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    GlassButton(onClick = onClose, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = label) {
        Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.ports_news_close), maxLines = 1)
    }
    Button(onClick = onOpenPorts, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = label) {
        Icon(Icons.Filled.Extension, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.ports_news_open), maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Labels(modifier: Modifier, content: @Composable () -> Unit) = FlowRow(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) { content() }

@Composable
private fun Label(text: String, icon: ImageVector) = GlassChip(text, leading = { Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp)) })

private fun SourceBrand.label(): Int = when (this) {
    SourceBrand.NINTENDO -> R.string.brand_nintendo
    SourceBrand.PLAYSTATION -> R.string.platform_ps1
    SourceBrand.XBOX -> R.string.platform_xbox
    SourceBrand.SEGA -> R.string.platform_dreamcast
    SourceBrand.ARCADE -> R.string.platform_arcade
    SourceBrand.PC -> R.string.platform_pc_other
}

private fun SourceBrand.color(): Color = when (this) {
    SourceBrand.NINTENDO -> PortColors.Nintendo
    SourceBrand.PLAYSTATION -> PortColors.PlayStation
    SourceBrand.XBOX -> PortColors.Xbox
    SourceBrand.SEGA, SourceBrand.ARCADE, SourceBrand.PC -> PortColors.Pc
}

/** The covers of the row [row] of a wall of [rows] rows of [across]: each row starts elsewhere in the [covers], so the same one is never above itself, however few there are. */
internal fun wallRow(covers: Int, row: Int, rows: Int, across: Int): List<Int> = if (covers == 0) emptyList() else List(across) { (row * covers / rows + it) % covers }

/**
 * Three leaning rows of covers that glide a little, each its own way, then rest: nothing is drawn again once they are still, and with the animations of the device turned off they
 * are at rest from the start. Only layers move, and the fading is one mask over the whole.
 */
@Composable
private fun CoverWall(covers: List<ImageBitmap>, sideways: Boolean, modifier: Modifier) {
    val glide = remember { Animatable(0f) }
    LaunchedEffect(Unit) { glide.animateTo(1f, tween(GLIDE_MS, easing = LinearOutSlowInEasing)) }
    BoxWithConstraints(
        modifier
            .clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fading = arrayOf(0f to Color.Black, 0.6f to Color.Black, 0.99f to Color.Transparent)
                drawRect(if (sideways) Brush.horizontalGradient(*fading) else Brush.verticalGradient(*fading), blendMode = BlendMode.DstIn)
            },
        contentAlignment = Alignment.Center,
    ) {
        val height = maxHeight * 0.52f
        val width = height * 2 / 3
        val gap = 10.dp
        // Enough on each side for the lean and the glide.
        val across = ((maxWidth + 6 * width) / (width + gap)).toInt()
        Column(
            Modifier.wrapContentSize(unbounded = true).graphicsLayer { rotationZ = LEAN },
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            repeat(ROWS) { row ->
                val way = if (row % 2 == 0) 1f else -1f
                Row(Modifier.graphicsLayer { translationX = way * (glide.value - 0.5f) * GLIDE_COVERS * width.toPx() }, horizontalArrangement = Arrangement.spacedBy(gap)) {
                    wallRow(covers.size, row, ROWS, across).forEach { index -> Cover(covers[index], width, height) }
                }
            }
        }
    }
}

@Composable
private fun Cover(cover: ImageBitmap, width: Dp, height: Dp) {
    val shape = RoundedCornerShape(12.dp)
    Image(cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(width, height).clip(shape).border(1.dp, Color.White.copy(alpha = 0.18f), shape))
}

/** Under this height the words do not fit under the pictures. */
private val LOW = 480.dp

/** What the words, the buttons and the margins take of the window. */
private val WORDS = 425.dp

private const val ROWS = 3
private const val LEAN = -8f
private const val GLIDE_MS = 12_000

/** How far a row glides, in covers. */
private const val GLIDE_COVERS = 1.4f
