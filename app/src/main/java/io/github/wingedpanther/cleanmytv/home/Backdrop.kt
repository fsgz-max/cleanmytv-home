package io.github.wingedpanther.cleanmytv.home

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.FilterQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// Why this file exists: on a Mali-450 class GPU (RK3328, Amlogic S905X boxes) the colour, the wallpaper,
// its dim and the layout's shades were four blended full-screen layers, redrawn on every frame. Measured
// on an A95X R3, that was a third of the frame. Here they become one opaque draw:
//  - no wallpaper (the default): one vertical gradient the GPU computes, no texture at all;
//  - a wallpaper, or the split layout's sideways shade: one bitmap baked on the CPU, in 16-bit colour,
//    which halves what the GPU reads per frame (reading a full-screen 32-bit bitmap alone cost 14 ms).

/**
 * Whether this box really has plenty of memory. Some boxes fake 4 GB in /proc/meminfo, so this counts the
 * pages the kernel manages instead, and trusts the firmware's own low-RAM flag first.
 */
internal object Ram {
    @Volatile private var big: Boolean? = null

    fun big(ctx: Context): Boolean = big ?: measure(ctx).also { big = it }

    private fun measure(ctx: Context): Boolean {
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return false
        if (am.isLowRamDevice) return false
        val bytes = physical().takeIf { it > 0 } ?: ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
        return bytes >= 3L shl 30
    }

    /** The memory the kernel really manages, in bytes, or 0 when the box won't say. */
    fun physical(): Long = runCatching {
        File("/proc/zoneinfo").readLines().map { it.trim() }.filter { it.startsWith("present ") }
            .sumOf { it.substringAfter("present").trim().toLong() } * 4096
    }.getOrDefault(0L)
}

/** The shade under the rows: clear for the top third, then the ground at 80% at the bottom. */
internal const val SCRIM_FROM = 0.35f
internal const val SCRIM_ALPHA = 0.8f
/** Shelf: the ground at 60% at the top, gone 420 px down. Split: 70% at the left, gone 900 px across. */
internal const val SHELF_SHADE_PX = 420f
internal const val SPLIT_SHADE_PX = 900f

/** The whole background in one opaque draw. */
internal sealed interface Backdrop {
    /** Baked on the CPU: the wallpaper, or a shade that runs sideways. */
    class Picture(val image: ImageBitmap) : Backdrop
    /** Colours that only change top to bottom, as stops over the screen's height. */
    class Gradient(val stops: Array<Pair<Float, Color>>, val height: Float) : Backdrop {
        /**
         * The gradient as a 2-pixel-wide strip, stretched over the screen. A Mali-450 computes a gradient
         * shader slowly (11 ms a frame at 1080p) but samples a tiny texture almost for free.
         */
        val strip: ImageBitmap = run {
            val rows = (height / 4f).toInt().coerceIn(64, 512)
            val px = IntArray(2 * rows)
            for (i in 0 until rows) { val c = colourAt((i + 0.5f) / rows * height).toArgb(); px[2 * i] = c; px[2 * i + 1] = c }
            Bitmap.createBitmap(px, 2, rows, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) }.asImageBitmap()
        }
        fun colourAt(y: Float): Color {
            val f = (y / height).coerceIn(0f, 1f)
            val i = stops.indexOfLast { it.first <= f }.coerceIn(0, stops.size - 2)
            val (f0, c0) = stops[i]; val (f1, c1) = stops[i + 1]
            return lerp(c0, c1, if (f1 > f0) ((f - f0) / (f1 - f0)).coerceIn(0f, 1f) else 0f)
        }
    }
}

/** The backdrop, for anything that has to blend into it (the fade over the top of the rows). */
internal val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * The background for a screen of [size]. A gradient is worked out at once; a picture is baked in the
 * background, and until it is ready (or with the fireplace, [enabled] false) this is null and the caller
 * draws the layers one by one. A new picture replaces the old one only once it is ready.
 */
@Composable
internal fun rememberBackdrop(cfg: HomeConfig, wallpaper: ImageBitmap?, enabled: Boolean, size: IntSize, ground: Color): Backdrop? {
    val gradient = remember(enabled, size, cfg.background, cfg.layout, wallpaper, ground) {
        if (!enabled || wallpaper != null || cfg.layout == "split" || size.height <= 0) null
        else gradientFor(Color(cfg.background), ground, cfg.layout, size.height.toFloat())
    }
    var picture by remember { mutableStateOf<Backdrop.Picture?>(null) }
    val wantPicture = enabled && gradient == null && size.width > 0 && size.height > 0
    LaunchedEffect(wantPicture, size, cfg.background, cfg.wallpaperDim, cfg.layout, wallpaper, cfg.wallFull) {
        if (!wantPicture) { picture = null; return@LaunchedEffect }
        picture = withContext(Dispatchers.Default) {
            runCatching {
                Backdrop.Picture(bake(size.width, size.height, cfg.background.toInt(), wallpaper?.asAndroidBitmap(), cfg.wallpaperDim, cfg.layout, ground.toArgb(), cfg.wallFull).asImageBitmap())
            }.getOrNull()
        }
    }
    return gradient ?: picture
}

/**
 * A baked picture on a SurfaceView of its own, painted into it once. The display hardware lays that plane
 * under Home's window, as with a living wallpaper, so scrolling and the shelf's slide no longer read a
 * full-screen bitmap on the GPU every frame. On the A95X (Mali-450), scrolling into All apps over the
 * 32-bit picture drawn in the window: 30% slow frames, GPU 8.4 ms a frame; as a plane the picture costs
 * the GPU nothing after the first paint.
 */
@Composable
internal fun BackdropSurface(picture: Backdrop.Picture) {
    androidx.compose.runtime.key(picture) {
        androidx.compose.ui.viewinterop.AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
            val bmp = picture.image.asAndroidBitmap()
            android.view.SurfaceView(c).apply {
                holder.setFormat(if (bmp.config == Bitmap.Config.RGB_565) android.graphics.PixelFormat.RGB_565 else android.graphics.PixelFormat.RGBX_8888)
                holder.addCallback(object : android.view.SurfaceHolder.Callback {
                    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                    private fun paint(h: android.view.SurfaceHolder, w: Int, hgt: Int) {
                        if (w <= 0 || hgt <= 0) return
                        runCatching {
                            val canvas = runCatching { h.surface.lockHardwareCanvas() }.getOrNull() ?: h.lockCanvas() ?: return
                            try { canvas.drawBitmap(bmp, null, Rect(0, 0, w, hgt), paint) } finally {
                                if (canvas.isHardwareAccelerated) h.surface.unlockCanvasAndPost(canvas) else h.unlockCanvasAndPost(canvas)
                            }
                        }.onFailure { android.util.Log.w(TAG, "wallpaper plane: $it") }
                    }
                    override fun surfaceCreated(h: android.view.SurfaceHolder) = paint(h, h.surfaceFrame.width(), h.surfaceFrame.height())
                    override fun surfaceChanged(h: android.view.SurfaceHolder, format: Int, w: Int, hgt: Int) = paint(h, w, hgt)
                    override fun surfaceDestroyed(h: android.view.SurfaceHolder) {}
                })
            }
        })
    }
}

/** Draws the backdrop: one opaque pass, in its own render node so the tiles never re-record it. */
@Composable
internal fun BackdropLayer(backdrop: Backdrop) {
    when (backdrop) {
        is Backdrop.Picture -> Image(backdrop.image, null, Modifier.fillMaxSize().graphicsLayer(), contentScale = ContentScale.FillBounds)
        is Backdrop.Gradient -> Box(Modifier.fillMaxSize().graphicsLayer().drawBehind {
            drawImage(backdrop.strip, IntOffset.Zero, IntSize(backdrop.strip.width, backdrop.strip.height), IntOffset.Zero,
                IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low)
        })
    }
}

/**
 * What lies over a living wallpaper so the rows stay readable: the dim, the scrim under the rows and the
 * shelf's top shade, folded into one see-through colour per height, as a 2-pixel strip stretched over the
 * screen (cheap for a Mali-450, like the gradient backdrop). Layers: black at [dim], then the ground at the
 * scrim, then the ground at the shade; the strip holds the colour and alpha that do all three at once.
 */
internal fun liveShade(dim: Int, ground: Color, layout: String, h: Float): ImageBitmap {
    val rows = (h / 4f).toInt().coerceIn(64, 512)
    val d = dim.coerceIn(0, 100) / 100f
    val g = ground.toArgb()
    val px = IntArray(2 * rows)
    for (i in 0 until rows) {
        val y = (i + 0.5f) / rows * h
        val s = if (y <= h * SCRIM_FROM) 0f else SCRIM_ALPHA * (y - h * SCRIM_FROM) / (h * (1f - SCRIM_FROM))
        val top = if (layout == "rail" || y >= SHELF_SHADE_PX) 0f else 0.6f * (1f - y / SHELF_SHADE_PX)
        val a = 1f - (1f - d) * (1f - s) * (1f - top)
        val k = if (a > 0f) (s * (1f - top) + top) / a else 0f
        fun ch(shift: Int) = (((g shr shift) and 0xFF) * k).toInt().coerceIn(0, 255)
        val c = ((a * 255).toInt().coerceIn(0, 255) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        px[2 * i] = c; px[2 * i + 1] = c
    }
    return Bitmap.createBitmap(px, 2, rows, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Draws [strip] (liveShade) over the whole screen. */
@Composable
internal fun LiveShadeLayer(strip: ImageBitmap) {
    Box(Modifier.fillMaxSize().graphicsLayer().drawBehind {
        drawImage(strip, IntOffset.Zero, IntSize(strip.width, strip.height), IntOffset.Zero,
            IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low)
    })
}

/** Colour, the scrim and the shelf's top shade, composited at enough heights to follow their curves. */
private fun gradientFor(background: Color, ground: Color, layout: String, h: Float): Backdrop.Gradient {
    val bg = background.copy(alpha = 1f)
    fun over(top: Color, a: Float, under: Color) = lerp(under, top.copy(alpha = 1f), a.coerceIn(0f, 1f))
    fun at(y: Float): Color {
        val scrim = if (y <= h * SCRIM_FROM) 0f else SCRIM_ALPHA * (y - h * SCRIM_FROM) / (h * (1f - SCRIM_FROM))
        val top = if (layout == "rail" || y >= SHELF_SHADE_PX) 0f else 0.6f * (1f - y / SHELF_SHADE_PX)
        return over(ground, top, over(ground, scrim, bg))
    }
    val ys = (0..16).map { h * it / 16f } + listOf(h * SCRIM_FROM, SHELF_SHADE_PX.coerceAtMost(h))
    val stops = ys.distinct().sorted().map { y -> (y / h) to at(y) }.toTypedArray()
    return Backdrop.Gradient(stops, h)
}

private fun bake(w: Int, h: Int, background: Int, wall: Bitmap?, dim: Int, layout: String, ground: Int, full: Boolean): Bitmap {
    // 16-bit, dithered: half the bytes for the GPU to read every frame, and no visible banding on a TV.
    // 32-bit when asked: the picture's own colours, at the cost of that bandwidth.
    val out = Bitmap.createBitmap(w, h, if (full) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565).apply { setHasAlpha(false) }
    val c = Canvas(out)
    c.drawColor(background or 0xFF000000.toInt())
    if (wall != null && wall.width > 0 && wall.height > 0) {
        // ContentScale.Crop: fill the screen, centred, cut what sticks out.
        val scale = maxOf(w / wall.width.toFloat(), h / wall.height.toFloat())
        val sw = (w / scale).toInt().coerceAtMost(wall.width)
        val sh = (h / scale).toInt().coerceAtMost(wall.height)
        val sx = (wall.width - sw) / 2
        val sy = (wall.height - sh) / 2
        c.drawBitmap(wall, Rect(sx, sy, sx + sw, sy + sh), RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint(Paint.DITHER_FLAG).apply { color = android.graphics.Color.argb(dim.coerceIn(0, 100) * 255 / 100, 0, 0, 0) })
    }
    val p = Paint(Paint.DITHER_FLAG)
    val clear = ground and 0x00FFFFFF
    fun shade(alpha: Float) = (((alpha * 255).toInt() and 0xFF) shl 24) or (ground and 0x00FFFFFF)
    p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(clear, clear, shade(SCRIM_ALPHA)), floatArrayOf(0f, SCRIM_FROM, 1f), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    p.shader = when (layout) {
        "split" -> LinearGradient(0f, 0f, SPLIT_SHADE_PX, 0f, shade(0.7f), clear, Shader.TileMode.CLAMP)
        "rail" -> null // the rail draws its own shade: it widens with focus
        else -> LinearGradient(0f, 0f, 0f, SHELF_SHADE_PX, shade(0.6f), clear, Shader.TileMode.CLAMP)
    }
    if (p.shader != null) c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    return out
}

/**
 * The fade over the top edge of the rows. It used to be an offscreen layer over the whole list, redrawn
 * on every frame anything in the list moved. Now it is a strip of the backdrop drawn over the rows, solid
 * at the top and clear at the bottom. Without a backdrop (the fireplace behind Home) the edge stays hard.
 */
@Composable
internal fun TopFade(modifier: Modifier) {
    val bg = LocalBackdrop.current ?: return
    var origin by remember { mutableStateOf(Offset.Zero) }
    val bitmapShader = remember(bg) { (bg as? Backdrop.Picture)?.let { BitmapShader(it.image.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } }
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    val matrix = remember { Matrix() }
    Box(
        modifier
            .onGloballyPositioned { origin = it.positionInRoot() }
            .graphicsLayer()
            .drawBehind {
                when (bg) {
                    is Backdrop.Gradient -> {
                        val top = bg.colourAt(origin.y)
                        drawRect(Brush.verticalGradient(listOf(top, top.copy(alpha = 0f)), endY = size.height))
                    }
                    is Backdrop.Picture -> {
                        val shader = bitmapShader ?: return@drawBehind
                        matrix.setTranslate(-origin.x, -origin.y)
                        shader.setLocalMatrix(matrix)
                        val mask = LinearGradient(0f, 0f, 0f, size.height, android.graphics.Color.BLACK, android.graphics.Color.TRANSPARENT, Shader.TileMode.CLAMP)
                        paint.shader = ComposeShader(shader, mask, PorterDuff.Mode.DST_IN)
                        drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
                    }
                }
            }
    )
}
