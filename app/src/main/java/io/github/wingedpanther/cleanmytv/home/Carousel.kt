package io.github.wingedpanther.cleanmytv.home

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val C_TEXT = Color(0xFFF0EBE5)
private val C_MUTED = Color(0xFFD7CFC4)

/**
 * Decoded pictures, small: the centre card at half size, the neighbours at a quarter. About 6 MB at most;
 * on boxes with plenty of real memory, room for every theme's pictures, so browsing never waits.
 */
@Volatile private var thumbCache: LruCache<String, ImageBitmap>? = null

private fun thumbs(ctx: Context): LruCache<String, ImageBitmap> = thumbCache ?: synchronized(ThemeThumbs) {
    thumbCache ?: object : LruCache<String, ImageBitmap>(if (Ram.big(ctx)) 96 shl 20 else 6 shl 20) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }.also { thumbCache = it }
}

/** The carousel's first card: the living wallpapers (video loops), one "picture" per loop. */
private const val LIVE = "live"

private fun decode(ctx: Context, id: String, v: Int, sample: Int): ImageBitmap? {
    // A loop's still is keyed by the loop's name, so adding a loop never shows another one's picture.
    val loop = if (id == LIVE) LiveWall.list(ctx).getOrNull(v)?.first ?: return null else null
    val key = if (loop != null) "$LIVE:$loop:$sample" else "$id:$v:$sample"
    thumbs(ctx).get(key)?.let { return it }
    val file = if (loop != null) LiveWall.thumb(ctx, loop) ?: return null else ThemePack.picture(ctx, id, v)
    return runCatching {
        // The loops' stills are 960 px wide already: half the sample of a 1920 px theme picture.
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = if (id == LIVE) (sample / 2).coerceAtLeast(1) else sample })?.asImageBitmap()
    }.getOrNull()?.also { thumbs(ctx).put(key, it) }
}

object ThemeThumbs {
    /** A new set of themes came in: the decoded pictures are of the old ones. */
    fun forget() { thumbCache?.evictAll() }

    /** On big-memory boxes, decodes every theme picture the carousel shows, off the main thread. */
    fun preload(ctx: Context) {
        if (!Ram.big(ctx)) return
        for (t in ThemePack.list(ctx)) {
            decode(ctx, t.id, 0, 4) // as a neighbour
            for (v in 0 until t.pictures) decode(ctx, t.id, v, 2) // in the centre
        }
    }
}

@Composable
private fun picture(ctx: Context, id: String, v: Int, sample: Int): ImageBitmap? {
    val key = "$id:$v:$sample" // the state's key; decode() keys its cache by the loop's name
    // The state outlives a change of key, so set it on every key: the old theme's picture never stays (#68).
    val img by produceState(thumbs(ctx).get(key), key) {
        value = thumbs(ctx).get(key) ?: withContext(Dispatchers.IO) { decode(ctx, id, v, sample) }
    }
    return img
}

/**
 * Themes on the TV, browsed with the remote: left and right for the theme, with its neighbours either side,
 * up and down for its pictures (the dots under the name). Nothing changes until OK.
 */
@Composable
fun ThemeCarousel(accent: Color, onClose: () -> Unit) {
    val ctx = LocalContext.current
    // Living wallpapers first, as one card whose pictures are the loops; then the still themes.
    val lives = remember { LiveWall.list(ctx) }
    val themes = remember {
        (if (lives.isEmpty()) emptyList() else listOf(PackTheme(LIVE, L("Living wallpapers", "Живые обои"), org.json.JSONObject(), lives.size,
            lives.map { LiveWall.credit(it.first).orEmpty() }))) + ThemePack.list(ctx)
    }
    val cfgNow = ConfigStore.config.value
    val liveNow = lives.indexOfFirst { it.first == cfgNow.liveWall }
    val now = cfgNow.wallpaperFrom.split(":")
    var t by remember { mutableIntStateOf(if (liveNow >= 0) 0 else themes.indexOfFirst { it.id == now.getOrNull(0) }.coerceAtLeast(0)) }
    var v by remember { mutableIntStateOf(if (liveNow >= 0) liveNow else if (themes.getOrNull(t)?.id == now.getOrNull(0)) now.getOrNull(1)?.toIntOrNull() ?: 0 else 0) }
    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color(0xF20B0F0C)).focusRequester(focus).focusable().onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || themes.isEmpty()) return@onKeyEvent false
                val n = themes[t].pictures
                when (e.key) {
                    Key.DirectionLeft -> { t = (t - 1 + themes.size) % themes.size; v = 0; true }
                    Key.DirectionRight -> { t = (t + 1) % themes.size; v = 0; true }
                    Key.DirectionUp -> { v = (v - 1 + n) % n; true }
                    Key.DirectionDown -> { v = (v + 1) % n; true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        // A loop plays over everything; a still theme stops it.
                        if (themes[t].id == LIVE) ConfigStore.update(ctx, org.json.JSONObject().put("live_wall", lives[v].first))
                        else { ThemePack.apply(ctx, themes[t], v); ConfigStore.update(ctx, org.json.JSONObject().put("live_wall", "")) }
                        onClose(); true
                    }
                    else -> false
                }
            },
            contentAlignment = Alignment.Center
        ) {
            if (themes.isEmpty()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(L("Drawing the themes…", "Рисую темы…"), color = C_TEXT, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                    Text(L("Home draws them once, in about a minute. Open this again in a moment.", "Это делается один раз и занимает около минуты. Откройте чуть позже."), color = C_MUTED, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp))
                }
                return@Box
            }
            // Two rings of neighbours, smaller and dimmer the further out, so more themes show at once.
            for (d in listOf(-2, 2, -1, 1)) {
                val i = ((t + d) % themes.size + themes.size) % themes.size
                if (themes.size < 3 && kotlin.math.abs(d) == 2) continue
                if (themes.size < 2) continue
                val w = if (kotlin.math.abs(d) == 1) 300.dp else 200.dp
                Card(ctx, themes[i], 0, w, 4, Modifier.offset(x = (if (kotlin.math.abs(d) == 1) 330.dp else 520.dp) * (if (d < 0) -1 else 1), y = (-24).dp).graphicsLayer { alpha = if (kotlin.math.abs(d) == 1) 0.6f else 0.3f })
            }
            val cur = themes[t]
            val pop by animateFloatAsState(1f, tween(200), label = "pop")
            Card(ctx, cur, v, 520.dp, 2, Modifier.offset(y = (-24).dp).graphicsLayer { scaleX = pop; scaleY = pop }.border(2.dp, accent.copy(alpha = 0.8f), RoundedCornerShape(14.dp)))
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 27.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val isLive = cur.id == LIVE
                Text(if (isLive) "${cur.name}: ${lives.getOrNull(v)?.second.orEmpty()}" else cur.name, color = C_TEXT, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                cur.credits.getOrNull(v)?.takeIf { it.isNotBlank() }?.let {
                    Text(if (isLive) L("Video: $it", "Видео: $it") else L("Photo: $it", "Фото: $it"), color = C_MUTED, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                }
                if (cur.pictures > 1) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(cur.pictures) { Box(Modifier.size(7.dp).background(if (it == v) accent else Color.White.copy(alpha = 0.25f), CircleShape)) }
                }
                Text(if (cur.id == LIVE) L("◀ ▶ themes   ▲ ▼ videos   OK to play it   Back to close", "◀ ▶ темы   ▲ ▼ видео   OK — включить   Назад — закрыть")
                     else L("◀ ▶ themes   ▲ ▼ pictures   OK to use it   Back to close", "◀ ▶ темы   ▲ ▼ картинки   OK — применить   Назад — закрыть"),
                    color = C_MUTED, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
            }
        }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        LaunchedEffect(Unit) { withContext(Dispatchers.IO) { ThemeThumbs.preload(ctx) } }
    }
}

@Composable
private fun Card(ctx: Context, theme: PackTheme, v: Int, w: Dp, sample: Int, modifier: Modifier) {
    val img = picture(ctx, theme.id, v, sample)
    Box(modifier.size(w, w * 9 / 16).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C2A1F))) {
        img?.let { Image(it, theme.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}
