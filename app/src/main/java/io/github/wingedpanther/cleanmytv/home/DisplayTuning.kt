package io.github.wingedpanther.cleanmytv.home

import android.util.Log
import java.util.concurrent.TimeUnit

/**
 * The TV output of Rockchip boxes: resolution, colour format, picture size and the colour sliders.
 * Rockchip's composer keeps them in persist.vendor.*.main properties and reads them again whenever
 * vendor.display.timeline changes. Setting those properties needs root or SELinux permissive; boxes that let apps
 * do either (many Rockchip TV boxes) get these rows in Quick settings, others don't.
 */
object DisplayTuning {
    /** A mode the TV can show, as the composer wants it: size, refresh and the CEA-861 timings. */
    class Mode(val drm: String, val label: String, val prop: String)

    /** The CEA-861 timings of the common progressive modes. The TV's own list decides which are offered. */
    private val CEA = listOf(
        Mode("3840x2160p60", "3840×2160 · 60", "3840x2160@60.000000-4016-4104-4400-2168-2178-2250-5"),
        Mode("3840x2160p50", "3840×2160 · 50", "3840x2160@50.000000-4896-4984-5280-2168-2178-2250-5"),
        Mode("3840x2160p30", "3840×2160 · 30", "3840x2160@30.000000-4016-4104-4400-2168-2178-2250-5"),
        Mode("3840x2160p25", "3840×2160 · 25", "3840x2160@25.000000-4896-4984-5280-2168-2178-2250-5"),
        Mode("3840x2160p24", "3840×2160 · 24", "3840x2160@24.000000-5116-5204-5500-2168-2178-2250-5"),
        Mode("1920x1080p60", "1920×1080 · 60", "1920x1080@60.000000-2008-2052-2200-1084-1089-1125-5"),
        Mode("1920x1080p50", "1920×1080 · 50", "1920x1080@50.000000-2448-2492-2640-1084-1089-1125-5"),
        Mode("1920x1080p24", "1920×1080 · 24", "1920x1080@24.000000-2558-2602-2750-1084-1089-1125-5"),
        Mode("1280x720p60", "1280×720 · 60", "1280x720@60.000000-1390-1430-1650-725-730-750-5"),
        Mode("1280x720p50", "1280×720 · 50", "1280x720@50.000000-1720-1760-1980-725-730-750-5"),
    )

    /** Rockchip's colour formats, as the composer names them, with what the panel shows. */
    val COLOURS = listOf(
        "Auto" to L("Auto", "Авто"),
        "RGB-8bit" to "RGB 8 bit", "RGB-10bit" to "RGB 10 bit",
        "YCBCR444-8bit" to "YCbCr 4:4:4", "YCBCR422-10bit" to "YCbCr 4:2:2 10 bit",
        "YCBCR420-8bit" to "YCbCr 4:2:0", "YCBCR420-10bit" to "YCbCr 4:2:0 10 bit",
    )

    class State(
        val modes: List<Mode>, val resolution: String, val colour: String,
        /** Left, top, right, bottom, in percent. */
        val overscan: List<Int>,
        val brightness: Int, val contrast: Int, val saturation: Int, val hue: Int,
    ) {
        /** The mode in use, or null when it's one this list doesn't offer (an interlaced one, say). */
        val mode: Mode? get() = modes.firstOrNull { it.prop == resolution }
        val width: Int get() = (overscan[0] + overscan[2]) / 2
        val height: Int get() = (overscan[1] + overscan[3]) / 2
    }

    /** How commands run: "su", "sh" (no root, but SELinux lets apps set these properties), or "" (neither). */
    @Volatile private var shell: String? = null

    /** True when Home can change the TV output on this box. Checked once, off the main thread. */
    fun available(): Boolean = (shell ?: detect().also { shell = it }).isNotEmpty()

    private fun detect(): String {
        if (exec(listOf("su", "-c", "id")).contains("uid=0")) return "su"
        // Boxes with SELinux permissive let any app set the composer's properties. Bumping the timeline
        // (the composer only reads the same settings again) and reading it back tells whether that works here.
        val probe = exec(listOf("sh", "-c", "t=\$(getprop vendor.display.timeline); n=\$((\${t:-0}+1)); setprop vendor.display.timeline \$n; [ \"\$(getprop vendor.display.timeline)\" = \"\$n\" ] && echo ok"))
        return if (probe.trim() == "ok") "sh" else ""
    }

    fun read(): State? {
        if (!available()) return null
        val out = run("getprop persist.vendor.resolution.main; getprop persist.vendor.color.main; getprop persist.vendor.overscan.main; " +
            "getprop persist.vendor.brightness.main; getprop persist.vendor.contrast.main; getprop persist.vendor.saturation.main; " +
            "getprop persist.vendor.hue.main; echo ---; cat /sys/class/drm/card0-HDMI-A-1/modes").lines()
        val tv = out.dropWhile { it != "---" }.drop(1).map { it.trim() }.toSet()
        fun num(i: Int) = out.getOrNull(i)?.trim()?.toIntOrNull()?.coerceIn(0, 100) ?: 50
        val over = Regex("(\\d+)").findAll(out.getOrNull(2).orEmpty()).map { it.value.toInt().coerceIn(50, 100) }.toList()
        return State(
            // Older kernels list "3840x2160p60", newer ones only "3840x2160": then every refresh of that size is
            // offered, and the 15-second revert covers one the TV can't show.
            modes = CEA.filter { it.drm in tv || it.drm.substringBefore('p') in tv }.ifEmpty { CEA.filter { it.drm.startsWith("1920") || it.drm.startsWith("1280") } },
            resolution = out.getOrNull(0)?.trim().orEmpty(),
            colour = out.getOrNull(1)?.trim()?.ifEmpty { "Auto" } ?: "Auto",
            overscan = if (over.size == 4) over else listOf(100, 100, 100, 100),
            brightness = num(3), contrast = num(4), saturation = num(5), hue = num(6),
        )
    }

    fun setResolution(prop: String) = apply("persist.vendor.resolution.main" to prop)
    fun setColour(value: String) = apply("persist.vendor.color.main" to value)
    fun setSize(width: Int, height: Int) =
        apply("persist.vendor.overscan.main" to "overscan $width,$height,$width,$height")
    fun setLevel(prop: String, value: Int) = apply("persist.vendor.$prop.main" to value.coerceIn(0, 100).toString())
    fun resetColour() = apply("persist.vendor.brightness.main" to "50", "persist.vendor.contrast.main" to "50",
        "persist.vendor.saturation.main" to "50", "persist.vendor.hue.main" to "50")

    /** Sets the properties, then has the composer read them again and SurfaceFlinger redraw at once. */
    private fun apply(vararg props: Pair<String, String>) {
        val safe = Regex("^[A-Za-z0-9 ,.@_-]+$")
        require(props.all { (k, v) -> safe.matches(k) && safe.matches(v) }) { "bad display value" }
        val sets = props.joinToString("; ") { (k, v) -> "setprop $k '$v'" }
        run("$sets; t=\$(getprop vendor.display.timeline); setprop vendor.display.timeline \$((\${t:-0}+1)); service call SurfaceFlinger 1004 >/dev/null 2>&1")
    }

    private fun run(cmd: String): String = exec(if (shell == "su") listOf("su", "-c", cmd) else listOf("sh", "-c", cmd))

    private fun exec(args: List<String>): String = runCatching {
        val p = ProcessBuilder(args).redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().use { it.readText() }
        if (!p.waitFor(5, TimeUnit.SECONDS)) p.destroy()
        text
    }.onFailure { Log.i(TAG, "display: no su ($it)") }.getOrDefault("")
}
