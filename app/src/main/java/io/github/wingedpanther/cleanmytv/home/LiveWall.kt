package io.github.wingedpanther.cleanmytv.home

import android.content.Context
import android.media.MediaPlayer
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

/**
 * Living wallpapers: seamless video loops behind Home (flights through nebulae in 3D, the Earth turning by
 * day and by night), cut from NASA visualizations, which are public domain.
 *
 * They play on a SurfaceView, which the display hardware lays under Home's window as a plane of its own:
 * the video costs the GPU nothing, and while nothing on Home changes, Home draws no frames at all. A loop is
 * an .mp4 in the app's external files folder ("live"), so adb can put one on the TV without root:
 * adb push cliffs.mp4 /sdcard/Android/data/io.github.wingedpanther.cleanmytv.home/files/live/
 */
object LiveWall {
    private val NAME = Regex("^[a-z0-9-]{1,40}$")

    private fun labels() = mapOf(
        "cliffs" to L("Cosmic Cliffs in 3D", "Космические скалы в 3D"),
        "catspaw" to L("Cat's Paw Nebula in 3D", "Туманность Кошачья Лапа в 3D"),
        "orion" to L("Flight through Orion", "Полёт сквозь туманность Ориона"),
        "earth-day" to L("Earth by day", "Земля днём"),
        "earth-night" to L("Earth at night", "Земля ночью"),
        "earth-lights" to L("City lights from space", "Огни городов из космоса"),
    )

    /** Who made each loop's video, shown with it in Quick settings. */
    fun credit(name: String): String? = when (name) {
        "cliffs", "orion" -> "NASA, ESA, CSA, STScI (visualization: F. Summers, G. Bacon et al.)"
        "catspaw" -> "NASA, ESA, CSA, STScI; ESO/J. Emerson/VISTA (CC BY)"
        "earth-day", "earth-night", "earth-lights" -> "NASA's Scientific Visualization Studio"
        else -> null
    }

    /** Frames a second the loop plays at, from the video track's format, else from its frame count; null when it won't say. */
    fun fps(file: File): Int? = trackFps(file) ?: countFps(file)

    private fun trackFps(file: File): Int? = runCatching {
        val ex = android.media.MediaExtractor()
        try {
            ex.setDataSource(file.path)
            (0 until ex.trackCount).map { ex.getTrackFormat(it) }
                .firstOrNull { it.getString(android.media.MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?.takeIf { it.containsKey(android.media.MediaFormat.KEY_FRAME_RATE) }
                ?.getInteger(android.media.MediaFormat.KEY_FRAME_RATE)
        } finally { ex.release() }
    }.getOrNull()

    private fun countFps(file: File): Int? = runCatching {
        android.media.MediaMetadataRetriever().run {
            try {
                setDataSource(file.path)
                val frames = extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()
                val ms = extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                if (frames != null && ms != null && ms > 0) ((frames * 1000 + ms / 2) / ms).toInt() else null
            } finally { release() }
        }
    }.getOrNull()

    private fun dir(ctx: Context): File? = ctx.getExternalFilesDir("live")

    /** A still of loop [name] for the theme carousel, taken 3 s in once and kept until the video changes. */
    fun thumb(ctx: Context, name: String): File? {
        val video = file(ctx, name) ?: return null
        val out = File(File(ctx.cacheDir, "live-thumbs"), "$name.jpg")
        if (out.isFile && out.lastModified() >= video.lastModified()) return out
        return runCatching {
            val r = android.media.MediaMetadataRetriever()
            try {
                r.setDataSource(video.path)
                val frame = r.getFrameAtTime(3_000_000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
                val small = android.graphics.Bitmap.createScaledBitmap(frame, 960, 540, true)
                out.parentFile?.mkdirs()
                out.outputStream().use { small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
                out
            } finally { r.release() }
        }.onFailure { Log.w(TAG, "living wallpaper still $name: $it") }.getOrNull()
    }

    /** The loops on this TV, as (name, label), in a fixed order: the known ones first. */
    fun list(ctx: Context): List<Pair<String, String>> {
        val names = dir(ctx)?.listFiles { f -> f.isFile && f.name.endsWith(".mp4") && f.length() > 0 }
            ?.map { it.name.removeSuffix(".mp4") }?.filter { NAME.matches(it) }.orEmpty()
        val known = labels()
        return names.sortedWith(compareBy({ known.keys.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }, { it }))
            .map { it to (known[it] ?: it) }
    }

    fun file(ctx: Context, name: String): File? =
        if (!NAME.matches(name)) null else dir(ctx)?.let { File(it, "$name.mp4") }?.takeIf { it.isFile && it.length() > 0 }
}

/**
 * Plays [file] on a loop, silent, filling the screen. The surface goes away whenever Home is hidden, which
 * releases the player, so nothing decodes while an app is in front; it starts again when Home comes back.
 * [paused] holds the picture still: the video costs about half a core (decoder, compositor), so a screen
 * saver left alone for long stops it and the box cools down.
 */
@Composable
internal fun LiveWallpaper(file: File, paused: Boolean, modifier: Modifier) {
    // A new loop needs a new view: the factory runs once, and its player would keep the first file (it used to:
    // only the first loop chosen ever played).
    key(file.path) { LoopView(file, paused, modifier) }
}

@Composable
private fun LoopView(file: File, paused: Boolean, modifier: Modifier) {
    AndroidView(modifier = modifier, factory = { c ->
        SurfaceView(c).apply { val loop = Loop(file); tag = loop; holder.addCallback(loop) }
    }, update = { v -> (v.tag as? Loop)?.paused = paused })
}

/** The player behind one SurfaceView: made when the surface appears, released when it goes. */
private class Loop(private val file: File) : SurfaceHolder.Callback {
    private var player: MediaPlayer? = null
    private var prepared = false
    var paused = false
        set(v) { field = v; follow() }

    private fun follow() {
        val p = player ?: return
        if (!prepared) return
        runCatching { if (paused) { if (p.isPlaying) p.pause() } else if (!p.isPlaying) p.start() }
    }

    override fun surfaceCreated(h: SurfaceHolder) {
        prepared = false
        player = runCatching {
            MediaPlayer().apply {
                setDisplay(h)
                setDataSource(file.path)
                isLooping = true
                setVolume(0f, 0f)
                setOnPreparedListener { p ->
                    runCatching { p.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING) }
                    prepared = true
                    // Started even when paused, for one frame: a player that never started shows nothing.
                    p.start()
                    if (paused) p.pause()
                }
                setOnErrorListener { _, what, extra -> Log.w(TAG, "living wallpaper ${file.name}: $what/$extra"); true }
                prepareAsync()
            }
        }.onFailure { Log.w(TAG, "living wallpaper ${file.name}: $it") }.getOrNull()
    }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hgt: Int) {}
    override fun surfaceDestroyed(h: SurfaceHolder) { runCatching { player?.release() }; player = null; prepared = false }
}
