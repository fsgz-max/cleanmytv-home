package io.github.wingedpanther.cleanmytv.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The themes Home puts on the TV itself, so the theme carousel works without the desktop app: Classic (no
 * picture, the cheapest background) and the NASA photo themes (NasaThemes). The drawn pictures of earlier
 * editions are gone; an older set of Home's own is replaced once, in the background.
 */
object BuiltInThemes {
    private const val W = 1920
    private const val H = 1080
    /** Bumped when the set changes; an older set of Home's own on the TV is made again once. */
    private const val EDITION = 5

    /** The plain look Home came with: no picture, so the background stays the cheap gradient. */
    const val CLASSIC = "classic"

    /** Every id Home's own sets ever had, so an old one is known as Home's (and the desktop app's is left alone). */
    private val IDS = setOf(CLASSIC, "aurora", "midnight", "nebula", "galaxy", "planet", "ember", "forest", "neon", "ocean", "sunset") + NasaThemes.IDS

    private fun look(accent: String, background: String, viz: String, peaks: Boolean) = JSONObject()
        .put("accent", accent).put("focus", "lift").put("background", background).put("wallpaper_dim", 0)
        .put("viz_style", viz).put("viz_colour", "accent").put("viz_peaks", peaks)

    /**
     * Makes the theme set if the TV has none, or Home's own set is an older edition.
     * A set the desktop app put on the TV is left alone. Safe to call on every start.
     */
    fun ensure(ctx: Context) {
        val have = ThemePack.list(ctx)
        val ours = have.all { it.id in IDS }
        if (have.isNotEmpty() && (!ours || ThemePack.builtInVersion(ctx) >= EDITION)) return
        val t0 = System.currentTimeMillis()
        runCatching {
            ThemePack.begin(ctx)
            val order = JSONArray()
            ThemePack.meta(ctx, JSONObject().put("id", CLASSIC).put("name", L("Classic", "Классика"))
                .put("look", look("#4CAF50", "#1C2A1F", "bars", true)))
            save(classicPreview(), ThemePack.target(ctx, "$CLASSIC:0"))
            order.put(CLASSIC)
            runCatching { NasaThemes.install(ctx, order) }.onFailure { Log.w(TAG, "NASA themes: $it") }
            ThemePack.stamp(ctx, EDITION)
            ThemePack.end(ctx, order)
            Log.i(TAG, "built-in themes made in ${System.currentTimeMillis() - t0} ms")
        }.onFailure { Log.w(TAG, "built-in themes: $it") }
    }

    private fun save(b: Bitmap, f: File) {
        f.parentFile?.mkdirs()
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        b.recycle()
    }

    /** What Classic looks like, for its card in the carousel. */
    private fun classicPreview(): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val ground = android.graphics.Color.parseColor("#1C2A1F")
        cv.drawColor(ground)
        val p = Paint(Paint.DITHER_FLAG)
        val g = ground and 0x00FFFFFF
        p.shader = LinearGradient(0f, 0f, 0f, H.toFloat(), intArrayOf(g, g, (0xCC shl 24) or g), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
        return b
    }
}

/** English or Russian, by the TV's language. Home's own words; everything else stays the system's. */
fun L(en: String, ru: String): String = if (java.util.Locale.getDefault().language == "ru") ru else en
