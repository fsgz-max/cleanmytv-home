package io.github.wingedpanther.cleanmytv.home

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.concurrent.TimeUnit

/** Shell commands for the System rows: as root on boxes that allow it, else as Home itself. */
internal object Shell {
    @Volatile private var root: Boolean? = null
    private val PKG = Regex("^[A-Za-z0-9_.]+$")

    fun root(): Boolean = root ?: exec(listOf("su", "-c", "id")).contains("uid=0").also { root = it }
    fun run(cmd: String): String = exec(if (root()) listOf("su", "-c", cmd) else listOf("sh", "-c", cmd))
    fun safePkg(pkg: String) = PKG.matches(pkg)

    fun exec(args: List<String>): String = runCatching {
        val p = ProcessBuilder(args).redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().use { it.readText() }
        if (!p.waitFor(8, TimeUnit.SECONDS)) p.destroy()
        text
    }.getOrDefault("")
}

/** The apps opened from Home, newest first, for the Recent row. Kept in a file of its own. */
object Recent {
    private const val MAX = 8
    private val _list = MutableStateFlow<List<String>>(emptyList())
    val list: StateFlow<List<String>> = _list
    @Volatile private var loaded = false
    private fun file(ctx: Context) = File(ctx.filesDir, "recent.json")

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        _list.value = runCatching { JSONArray(file(ctx).readText()).let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrDefault(emptyList())
    }

    fun add(ctx: Context, pkg: String) {
        load(ctx)
        val next = (listOf(pkg) + _list.value.filter { it != pkg }).take(MAX)
        _list.value = next
        runCatching { file(ctx).writeText(JSONArray(next).toString()) }
    }
}

/** What the System rows show: temperature, memory as the box really has it, network and storage. */
internal object SysInfo {
    fun temperature(): Int? = (0..4).mapNotNull { runCatching { File("/sys/class/thermal/thermal_zone$it/temp").readText().trim().toInt() }.getOrNull() }
        .maxOrNull()?.let { if (it > 1000) it / 1000 else it }

    /** Free and total bytes. Some boxes add fake gigabytes to /proc/meminfo, so total is the kernel's pages. */
    fun memory(): Pair<Long, Long> {
        val m = runCatching { File("/proc/meminfo").readLines() }.getOrDefault(emptyList()).associate { l ->
            l.substringBefore(':') to (l.substringAfter(':').trim().substringBefore(' ').toLongOrNull() ?: 0L) * 1024
        }
        val claimed = m["MemTotal"] ?: 0L
        val used = claimed - (m["MemAvailable"] ?: 0L)
        val real = Ram.physical().takeIf { it > 0 } ?: claimed
        return (real - used).coerceAtLeast(0) to real
    }

    fun storage(): Pair<Long, Long> = runCatching { StatFs(Environment.getDataDirectory().path).let { it.availableBytes to it.totalBytes } }.getOrDefault(0L to 0L)

    fun network(ctx: Context): Pair<String, String?> {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return L("Unknown", "Неизвестно") to null
        val net = cm.activeNetwork ?: return L("Not connected", "Нет подключения") to null
        val caps = cm.getNetworkCapabilities(net)
        val ip = cm.getLinkProperties(net)?.linkAddresses?.map { it.address }?.firstOrNull { it is java.net.Inet4Address }?.hostAddress
        val kind = when {
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> L("Cable", "Кабель")
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> {
                @Suppress("DEPRECATION") val info = runCatching { ctx.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo }.getOrNull()
                val band = info?.frequency?.let { if (it >= 4900) L("5 GHz", "5 ГГц") else L("2.4 GHz", "2,4 ГГц") }
                listOfNotNull("Wi-Fi", band, info?.linkSpeed?.takeIf { it > 0 }?.let { L("$it Mbit/s", "$it Мбит/с") }).joinToString(" · ")
            }
            else -> L("Connected", "Подключено")
        }
        return kind to ip
    }

    fun gb(b: Long): String = if (b >= 1L shl 30) String.format(java.util.Locale.ROOT, "%.1f", b / (1L shl 30).toDouble()).replace('.', if (L("en", "ru") == "ru") ',' else '.') + L(" GB", " ГБ")
        else "${b / (1L shl 20)}" + L(" MB", " МБ")
}

/** Apps that have a process now, from the activity manager's list (root, or the DUMP permission over ADB). */
internal object Running {
    /** [background]: only cached or previous, nothing on screen or serving (TorrServer's server is a service). */
    class OpenApp(val pkg: String, val label: String, val icon: ImageBitmap?, val background: Boolean)
    class Snapshot(val apps: List<OpenApp>, val allowed: Boolean)

    // "    Proc # 0: cch   B/ /CAC  trm: 0 12058:top.rootu.lampa/u0a77 (cch-act)", most important first.
    private val PROC = Regex("""Proc #\s*\d+:\s*(\S+).*?\s\d+:([A-Za-z0-9_.]+)(?::[A-Za-z0-9_.:]+)?/(?:u\d+[a-z]\d+|\d+)""")
    private val IDLE = setOf("cch", "prev", "svcb", "bkup", "home")

    fun snapshot(ctx: Context): Snapshot {
        // "processes" works on Android 9 and 10 alike ("lru" is 10+). Needs root or DUMP.
        val out = Shell.run("dumpsys activity processes")
        if (out.contains("Permission Denial") || !out.contains("ACTIVITY MANAGER")) return Snapshot(emptyList(), false)
        val pm = ctx.packageManager
        val states = LinkedHashMap<String, MutableList<String>>()
        // Sandboxed renderers belong to the app using the web engine (Lampa), not to Chrome: skip them.
        for (l in out.lines()) if ("sandboxed_process" !in l && "privileged_process" !in l)
            PROC.find(l)?.let { m -> states.getOrPut(m.groupValues[2]) { mutableListOf() }.add(m.groupValues[1]) }
        // Never offered: Home, the keyboard, and the web engine other apps draw with.
        val keep = setOfNotNull(ctx.packageName,
            android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/'),
            runCatching { android.webkit.WebView.getCurrentWebViewPackage()?.packageName }.getOrNull())
        val apps = states.keys
            .filter { it !in keep && (pm.getLeanbackLaunchIntentForPackage(it) != null || pm.getLaunchIntentForPackage(it) != null) }
            .mapNotNull { p ->
                runCatching {
                    val ai = pm.getApplicationInfo(p, 0)
                    OpenApp(p, pm.getApplicationLabel(ai).toString(), runCatching { pm.getApplicationIcon(ai).toBitmap(64, 64).asImageBitmap() }.getOrNull(),
                        states[p].orEmpty().all { it in IDLE })
                }.getOrNull()
            }
        return Snapshot(apps, true)
    }

    fun close(ctx: Context, pkg: String) {
        if (!Shell.safePkg(pkg)) return
        if (Shell.root()) Shell.run("am force-stop $pkg")
        else runCatching { ctx.getSystemService(ActivityManager::class.java)?.killBackgroundProcesses(pkg) }
    }
}

/** Screen off now, a sleep timer, and a restart. */
/**
 * The HDMI-CEC guard (assets/cecguard.sh): on the A95X the vendor's CEC service sometimes holds a core flat
 * out while the TV is off. The guard, a root shell loop, pauses it nine tenths of the time while it spins.
 * Home starts it once per boot on boxes with root and that service; it keeps running when Home doesn't.
 */
internal object CecGuard {
    private const val SVC = "/vendor/bin/hw/android.hardware.tv.cec@1.0-service"
    private const val STATE = "/data/local/tmp/cecguard.state"

    fun ensure(ctx: Context) {
        if (!File(SVC).exists() || !Shell.root()) return
        val script = File(ctx.filesDir, "cecguard.sh")
        val text = runCatching { ctx.assets.open("cecguard.sh").use { it.readBytes() } }.getOrNull() ?: return
        if (!script.isFile || !script.readBytes().contentEquals(text)) { script.writeBytes(text); script.setReadable(true, false) }
        // A guard from an older Home keeps running until the box restarts; the running one is found by its pid
        // file and its command line, so a recycled pid is not mistaken for it.
        Shell.run("p=\$(cat /data/local/tmp/cecguard.pid 2>/dev/null); " +
            "if [ -n \"\$p\" ] && grep -q cecguard /proc/\$p/cmdline 2>/dev/null; then :; " +
            "else nohup sh ${script.path} >/dev/null 2>&1 & fi")
    }

    /** "holding" while it holds the service back, "calm" when it watches, null when it isn't running here. */
    fun state(): String? = runCatching { File(STATE).readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
}

internal object Power {
    private val handler = Handler(Looper.getMainLooper())
    private val _timerEnd = MutableStateFlow(0L)
    /** When the sleep timer goes off, in uptime millis; 0 when it's off. */
    val timerEnd: StateFlow<Long> = _timerEnd
    private val fire = Runnable { _timerEnd.value = 0L; Thread { sleep() }.start() }

    /** Through the remote-button service when it's on, else as root. False when neither can. */
    fun sleep(): Boolean {
        if (KeyService.sleep()) return true
        if (!Shell.root()) return false
        Shell.run("input keyevent 223")
        return true
    }

    fun canSleep() = KeyService.running != null || Shell.root()

    fun setTimer(minutes: Int) {
        handler.removeCallbacks(fire)
        if (minutes <= 0) { _timerEnd.value = 0L; return }
        _timerEnd.value = android.os.SystemClock.uptimeMillis() + minutes * 60_000L
        handler.postAtTime(fire, _timerEnd.value)
    }

    fun reboot() { Thread { Shell.run(if (Shell.root()) "reboot" else "setprop sys.powerctl reboot") }.start() }
}

private val TIMER_MIN = listOf(0, 15, 30, 60, 90, 120)

/** The System part of Quick settings. */
internal fun LazyListScope.systemRows(ctx: Context, accent: Color, tick: Int, refresh: () -> Unit, onOpenApps: () -> Unit) {
    item("sys-title") { PanelTitle(L("System", "Система")) }
    item("sys-apps") {
        PanelRow(L("Open apps", "Открытые приложения"), L("OK", "OK"), L("See what is running and close it", "Посмотреть и закрыть ненужные"), accent) { onOpenApps() }
    }
    item("sys-memory") {
        var mem by remember { mutableStateOf(SysInfo.memory()) }
        var busy by remember { mutableStateOf(false) }
        LaunchedEffect(tick) { mem = withContext(Dispatchers.IO) { SysInfo.memory() } }
        PanelRow(L("Memory", "Память"), if (busy) L("Freeing…", "Освобождаю…") else L("${SysInfo.gb(mem.first)} free of ${SysInfo.gb(mem.second)}", "Свободно ${SysInfo.gb(mem.first)} из ${SysInfo.gb(mem.second)}"),
            L("OK closes apps waiting in the background", "OK — закрыть свёрнутые приложения"), accent) {
            if (busy) return@PanelRow
            busy = true
            Thread {
                val open = Running.snapshot(ctx)
                for (a in open.apps) if (a.background) Running.close(ctx, a.pkg)
                Handler(Looper.getMainLooper()).postDelayed({ busy = false; refresh() }, 800)
            }.start()
        }
    }
    item("sys-cpu") {
        val t = remember(tick) { SysInfo.temperature() }
        PanelRow(L("Processor", "Процессор"), t?.let { "$it °C" } ?: "—", if ((t ?: 0) >= 80) L("Hot: give the box some air", "Горячо: дайте приставке воздуха") else null, accent) {}
    }
    CecGuard.state()?.let { s ->
        item("sys-cec") {
            PanelRow(L("HDMI-CEC guard", "Сторож HDMI-CEC"), if (s == "holding") L("Holding the service back", "Сдерживает службу") else L("Watching", "Следит"),
                L("Keeps the TV-control service from heating the box while the TV is off", "Не даёт службе управления телевизором греть приставку, пока ТВ выключен"), accent) {}
        }
    }
    item("sys-net") {
        val (kind, ip) = remember(tick) { SysInfo.network(ctx) }
        PanelRow(L("Connection", "Подключение"), kind, ip, accent) {}
    }
    item("sys-disk") {
        val (free, total) = remember(tick) { SysInfo.storage() }
        PanelRow(L("Storage", "Хранилище"), L("${SysInfo.gb(free)} free of ${SysInfo.gb(total)}", "Свободно ${SysInfo.gb(free)} из ${SysInfo.gb(total)}"), null, accent) {}
    }
    item("sys-timer") {
        val end by Power.timerEnd.collectAsState()
        val left = if (end == 0L) 0 else ((end - android.os.SystemClock.uptimeMillis()) / 60_000L + 1).toInt().coerceAtLeast(1)
        val cur = if (end == 0L) 0 else TIMER_MIN.indices.minBy { kotlin.math.abs(TIMER_MIN[it] - left) }.coerceAtLeast(1)
        val can = Power.canSleep()
        fun set(i: Int) { Power.setTimer(TIMER_MIN[i.coerceIn(0, TIMER_MIN.size - 1)]); refresh() }
        PanelRow(L("Sleep timer", "Таймер сна"), if (end == 0L) L("Off", "Выкл") else L("In $left min", "Через $left мин"),
            if (!can) L("Needs the remote-button service", "Нужна служба кнопок пульта") else L("The box sleeps even during a film", "Приставка уснёт даже во время фильма"), accent,
            Modifier.onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || !can) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { set(cur - 1); true }
                    Key.DirectionRight -> { set(cur + 1); true }
                    else -> false
                }
            }, arrows = can) { if (can) set((cur + 1) % TIMER_MIN.size) }
    }
    item("sys-reboot") {
        var armed by remember { mutableStateOf(false) }
        PanelRow(L("Restart", "Перезагрузка"), if (armed) L("OK again to restart", "OK ещё раз — перезагрузить") else L("OK", "OK"), null, accent) {
            if (armed) Power.reboot() else armed = true
        }
    }
}

private val D_TEXT = Color(0xFFF0EBE5)
private val D_MUTED = Color(0xFFD7CFC4)

/** The apps running now: OK closes one, right opens it, the first row closes the ones in the background. */
@Composable
internal fun OpenAppsDialog(accent: Color, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var snap by remember { mutableStateOf<Running.Snapshot?>(null) }
    LaunchedEffect(tick) { snap = withContext(Dispatchers.IO) { Running.snapshot(ctx) } }
    val first = remember { FocusRequester() }
    // After closing one, focus goes to the app that took its place, never back up to "Close all".
    val rows = remember { HashMap<String, FocusRequester>() }
    var landed by remember { mutableStateOf(false) }
    var after by remember { mutableIntStateOf(-1) }
    fun closeThen(pkgs: List<String>) {
        Thread { pkgs.forEach { Running.close(ctx, it) }; Handler(Looper.getMainLooper()).postDelayed({ tick++ }, 600) }.start()
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
            Column(Modifier.width(560.dp).background(Color(0xFF2D3A2E), RoundedCornerShape(16.dp)).padding(24.dp)) {
                Text(L("Open apps", "Открытые приложения"), color = D_TEXT, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                val s = snap
                val note = when {
                    s == null -> L("Looking…", "Смотрю…")
                    !s.allowed -> L("This box doesn't let Home see other apps. Grant it the DUMP permission over ADB.", "Эта приставка не даёт лаунчеру видеть другие приложения. Нужно разрешение DUMP по ADB.")
                    s.apps.isEmpty() -> L("No other apps are open.", "Других открытых приложений нет.")
                    else -> L("OK closes an app. Right opens it.", "OK — закрыть приложение. Вправо — открыть его.")
                }
                Text(note, color = D_MUTED, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                if (s != null && s.apps.isNotEmpty()) LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Services (TorrServer's server, music) keep working: only one at a time, on purpose.
                    item("all") {
                        val idle = s.apps.filter { it.background }
                        PanelRow(L("Close the ones in the background", "Закрыть свёрнутые"), idle.size.toString(),
                            L("Apps that work (like TorrServer) only one by one", "Работающие (например, TorrServer) — только по одному"), accent,
                            Modifier.focusRequester(first)) { closeThen(idle.map { it.pkg }) }
                    }
                    s.apps.forEachIndexed { i, a -> item(a.pkg) {
                        PanelRow(a.label, L("Close", "Закрыть"), if (a.background) L("In the background", "Свёрнуто") else L("Working (service or on screen)", "Работает (служба или на экране)"), accent,
                            Modifier.onPreviewKeyEvent { e ->
                                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) {
                                    val pm = ctx.packageManager
                                    (pm.getLeanbackLaunchIntentForPackage(a.pkg) ?: pm.getLaunchIntentForPackage(a.pkg))?.let { i ->
                                        runCatching { ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Log.w(TAG, "open ${a.pkg}: $it") }
                                        onClose()
                                    }
                                    true
                                } else false
                            }.focusRequester(rows.getOrPut(a.pkg) { FocusRequester() }), icon = a.icon) { after = i; closeThen(listOf(a.pkg)) }
                    } }
                }
            }
        }
        LaunchedEffect(snap) {
            val apps = snap?.apps ?: return@LaunchedEffect
            if (!landed) { if (apps.isNotEmpty()) runCatching { first.requestFocus() }; landed = true; return@LaunchedEffect }
            if (after >= 0) {
                val next = apps.getOrNull(after.coerceAtMost(apps.size - 1))
                runCatching { next?.let { rows[it.pkg]?.requestFocus() } ?: first.requestFocus() }
                after = -1
            }
        }
    }
}

/**
 * Live numbers under the clock: CPU temperature, the frames Home really drew in the last second (counted by
 * the window's own frame metrics, so 0 while Home sits still), the living wallpaper's video rate, and free
 * memory as the box really has it. The line changes only when a number does, and the frames drawn in the
 * 0.4 s after it changed are not counted, so the line never keeps Home drawing by itself.
 */
@Composable
internal fun StatsLine(color: Color, size: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val cfg by ConfigStore.config.collectAsState()
    val counted = remember { java.util.concurrent.atomic.AtomicInteger() }
    // Frames drawn just after this line changed are its own: they are not counted.
    val quietUntil = remember { java.util.concurrent.atomic.AtomicLong(0L) }
    DisposableEffect(view) {
        var c: Context? = view.context
        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
        val window = (c as? android.app.Activity)?.window
        val thread = android.os.HandlerThread("fps").apply { start() }
        val listener = android.view.Window.OnFrameMetricsAvailableListener { _, _, _ ->
            if (System.nanoTime() > quietUntil.get()) counted.incrementAndGet()
        }
        runCatching { window?.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
        onDispose { runCatching { window?.removeOnFrameMetricsAvailableListener(listener) }; thread.quitSafely() }
    }
    var videoFps by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(cfg.liveWall) { videoFps = withContext(Dispatchers.IO) { LiveWall.file(ctx, cfg.liveWall)?.let { LiveWall.fps(it) } } }
    var text by remember { mutableStateOf("") }
    LaunchedEffect(videoFps) {
        var temp: Int? = null
        var free = 0L
        var n = 0
        while (true) {
            if (n % 3 == 0) withContext(Dispatchers.IO) { temp = SysInfo.temperature(); free = SysInfo.memory().first }
            n++
            val fps = counted.getAndSet(0)
            val parts = listOfNotNull(
                temp?.let { "$it °C" },
                L("$fps fps", "$fps к/с"),
                videoFps?.let { L("video $it", "видео $it") },
                L("${SysInfo.gb(free)} free", "своб. ${SysInfo.gb(free)}"),
            )
            val next = parts.joinToString("  ·  ")
            if (next != text) { quietUntil.set(System.nanoTime() + 400_000_000L); text = next }
            kotlinx.coroutines.delay(1000)
        }
    }
    if (text.isNotEmpty()) Text(text, color = color, fontSize = size, modifier = modifier)
}
