package io.github.wingedpanther.cleanmytv.home

import android.content.Context
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** The screen saver's choices, in minutes without a button press; 0 is off. */
private val IDLE_MINUTES = listOf(0, 5, 10, 20, 30, 60)

/** A Home setting the panel changes with left and right. */
private class HomeChoice(val key: String, val label: String, val options: List<String>, val current: Int, val hint: String? = null,
                         val onOk: (() -> Unit)? = null, val set: ((Int) -> Unit)?)

/**
 * The Home screen part of Quick settings: everything about how Home looks, changed on the TV with the remote.
 * The desktop app can still set all of it; these rows only offer the common choices.
 */
internal fun LazyListScope.homeRows(ctx: Context, accent: Color, tick: Int, refresh: () -> Unit, first: FocusRequester,
                                    onThemes: () -> Unit, onName: () -> Unit, onHidden: () -> Unit) {
    item("home-title") { PanelTitle(L("Home screen", "Главный экран")) }
    val cfg = ConfigStore.config.value
    fun put(vararg kv: Pair<String, Any>) {
        ConfigStore.update(ctx, JSONObject().apply { kv.forEach { (k, v) -> put(k, v) } })
        refresh()
    }
    fun pick(values: List<String>, now: String) = values.indexOf(now).coerceAtLeast(0)

    val themes = ThemePack.list(ctx)
    val themeNow = cfg.wallpaperFrom.substringBefore(":").ifEmpty { if (ConfigStore.wallpaper(ctx).exists()) "" else BuiltInThemes.CLASSIC }
    val layouts = listOf("shelf", "split", "rail")
    val focuses = listOf("lift", "glow", "outline", "none")
    val icons = listOf("banner", "colour", "mono", "duo")
    val names = if (!cfg.showNames) 2 else if (cfg.nameFocus) 1 else 0
    val clocks = listOf("time_date", "time", "off")
    val city = weatherCity()
    val lives = LiveWall.list(ctx)

    val rows = listOf(
        HomeChoice("theme", L("Theme", "Тема"),
            if (themes.isEmpty()) listOf(L("Drawing the themes…", "Рисую темы…")) else themes.map { it.name },
            themes.indexOfFirst { it.id == themeNow }.coerceAtLeast(0), L("OK shows them all", "OK — все темы с картинками"), onThemes,
            if (themes.isEmpty()) null else { i -> ThemePack.apply(ctx, themes[i], 0); refresh() }),
        HomeChoice("wallcolour", L("Wallpaper colour", "Цвет обоев"), listOf(L("16-bit, smoother", "16 бит — плавнее"), L("32-bit, truer", "32 бит — точнее")),
            if (cfg.wallFull) 1 else 0, L("32-bit makes the graphics chip work harder", "32 бит сильнее нагружает видеокарту"),
            set = { i -> put("wall_full" to (i == 1)) }),
        HomeChoice("livewall", L("Living wallpaper", "Живые обои"), listOf(L("Off", "Выкл")) + lives.map { it.second },
            lives.indexOfFirst { it.first == cfg.liveWall }.let { if (it < 0) 0 else it + 1 },
            if (lives.isEmpty()) L("No video loops on this TV yet", "На этой приставке пока нет видео")
            else LiveWall.credit(cfg.liveWall)?.let { L("Video: $it", "Видео: $it") } ?: L("A video loop behind Home", "Зацикленное видео за главным экраном"),
            set = if (lives.isEmpty()) null else { i -> put("live_wall" to (if (i == 0) "" else lives[i - 1].first)) }),
        HomeChoice("idle", L("Screen saver", "Заставка"), IDLE_MINUTES.map { if (it == 0) L("Off", "Выкл") else L("after $it min", "через $it мин") },
            IDLE_MINUTES.indexOfFirst { it >= cfg.idleMinutes }.let { if (it < 0) IDLE_MINUTES.size - 1 else it },
            L("The tiles fade away and the wallpaper, a big clock and the weather stay; any button brings them back. After an hour a living wallpaper holds still, so the box cools down.",
              "Плитки гаснут, остаются обои, крупные часы и погода; любая кнопка возвращает всё. Через час живые обои замирают, чтобы приставка остывала."),
            set = { i -> put("idle_minutes" to IDLE_MINUTES[i]) }),
        HomeChoice("stats", L("Live numbers", "Показатели"), listOf(L("Off", "Выкл"), L("On", "Вкл")),
            if (cfg.stats) 1 else 0, L("Temperature, frames a second and free memory under the clock", "Температура, кадры в секунду и свободная память под часами"),
            set = { i -> put("stats" to (i == 1)) }),
        HomeChoice("recent", L("Recent apps", "Недавние"), listOf(L("Off", "Выкл"), L("On", "Вкл")),
            if ("recent" in cfg.sections) 1 else 0, L("A row of the apps you opened last", "Ряд с последними открытыми приложениями"),
            set = { i ->
                val rest = cfg.sections.filter { it != "recent" }
                val next = if (i == 0) rest else rest.toMutableList().apply { add((indexOf("dock") + 1).coerceIn(0, size), "recent") }
                put("sections" to org.json.JSONArray(next))
            }),
        HomeChoice("layout", L("Layout", "Раскладка"), listOf(L("Shelf", "Полка"), L("Split", "Две колонки"), L("Rail", "Боковая панель")),
            pick(layouts, cfg.layout), set = { i -> put("layout" to layouts[i]) }),
        HomeChoice("focus", L("Focus", "Выделение"), listOf(L("Lift", "Подъём"), L("Glow", "Свечение"), L("Outline", "Рамка"), L("None", "Без эффекта")),
            pick(focuses, cfg.focus), set = { i -> put("focus" to focuses[i]) }),
        HomeChoice("icons", L("Icons", "Значки"), listOf(L("Banners", "Баннеры"), L("Colour", "Цветные"), L("Mono", "Монохром"), L("Duotone", "Дуотон")),
            pick(icons, cfg.iconStyle), set = { i -> put("icon_style" to icons[i]) }),
        HomeChoice("names", L("App names", "Подписи"), listOf(L("Always", "Всегда"), L("Focused app only", "Только у выбранной"), L("Off", "Скрыты")),
            names, set = { i -> put("show_names" to (i != 2), "name_focus" to (i == 1)) }),
        HomeChoice("clock", L("Clock", "Часы"), listOf(L("Time and date", "Время и дата"), L("Time", "Только время"), L("Off", "Скрыты")),
            pick(clocks, cfg.clock), set = { i -> put("clock" to clocks[i]) }),
        HomeChoice("bars", L("Music bars", "Музыкальные полосы"), listOf(L("Off", "Выкл"), L("On", "Вкл")),
            if (cfg.visualiser) 1 else 0, set = { i -> put("visualiser" to (i == 1)) }),
        HomeChoice("weather", L("Weather", "Погода"), listOf(L("Off", "Выкл"), cfg.weatherPlace.ifBlank { city }),
            if (cfg.weatherPlace.isBlank()) 0 else 1, L("Found by the TV's time zone", "Город — по часовому поясу ТВ"),
            set = { i -> if (i == 0) put("weather_place" to "") else findWeather(ctx, city, refresh) }),
        HomeChoice("hidden", L("Hidden apps", "Скрытые приложения"), listOf(if (cfg.hidden.isEmpty()) L("None", "Нет") else cfg.hidden.size.toString()), 0,
            L("OK shows them; hold OK on an app to hide it", "OK — список; скрыть: удерживайте OK на приложении"), onHidden, null),
        HomeChoice("greeting", L("Greeting", "Приветствие"), listOf(cfg.greeting.ifBlank { L("Off", "Выкл") }), 0,
            L("OK to type your name", "OK — ввести имя"), onName, null),
    )
    rows.forEachIndexed { n, c ->
        // Stable keys: a change redraws the row in place, so focus stays on it.
        item("home-${c.key}") {
            fun step(d: Int) {
                val set = c.set ?: return
                val i = (c.current + d).coerceIn(0, c.options.size - 1)
                if (i != c.current) set(i)
            }
            PanelRow(c.label, c.options.getOrElse(c.current) { "" }, c.hint, accent,
                Modifier.then(if (n == 0) Modifier.focusRequester(first) else Modifier).onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown || c.set == null) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionLeft -> { step(-1); true }
                        Key.DirectionRight -> { step(1); true }
                        else -> false
                    }
                },
                arrows = c.set != null,
            ) { c.onOk?.invoke() ?: c.set?.invoke((c.current + 1) % c.options.size) }
        }
    }
}

@Composable
internal fun PanelTitle(text: String) {
    Text(text, color = Color(0xFFD7CFC4), fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp))
}

/** The city in the TV's time zone, "Asia/Jerusalem" -> "Jerusalem". */
private fun weatherCity(): String = java.util.TimeZone.getDefault().id.substringAfterLast('/').replace('_', ' ').ifBlank { "London" }

/** Looks the city up on Open-Meteo, as the desktop app does, and turns the weather on. */
private fun findWeather(ctx: Context, city: String, refresh: () -> Unit) {
    Thread {
        runCatching {
            val lang = if (java.util.Locale.getDefault().language == "ru") "ru" else "en"
            val url = URL("https://geocoding-api.open-meteo.com/v1/search?count=1&format=json&language=$lang&name=" + URLEncoder.encode(city, "UTF-8"))
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val hit = JSONObject(body).getJSONArray("results").getJSONObject(0)
            val change = JSONObject().put("weather_place", hit.getString("name")).put("weather_lat", hit.getDouble("latitude"))
                .put("weather_lon", hit.getDouble("longitude"))
            android.os.Handler(android.os.Looper.getMainLooper()).post { ConfigStore.update(ctx, change); refresh() }
        }.onFailure { Log.w(TAG, "weather place $city: $it") }
    }.start()
}

/** The name in the greeting, typed with the remote's on-screen keyboard. Empty turns the greeting off. */
@Composable
internal fun NameDialog(accent: Color, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var text by remember { mutableStateOf(ConfigStore.config.value.greeting) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    fun save() { ConfigStore.update(ctx, JSONObject().put("greeting", text.trim().take(40))); onClose() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
            Column(Modifier.width(520.dp).background(Color(0xFF2D3A2E), RoundedCornerShape(16.dp)).padding(24.dp)) {
                Text(L("Your name for the greeting", "Имя для приветствия"), color = Color(0xFFF0EBE5), fontSize = 22.sp, fontWeight = FontWeight.Medium)
                Text(L("Leave it empty to turn the greeting off.", "Пустое поле выключает приветствие."), color = Color(0xFFD7CFC4), fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                BasicTextField(
                    value = text, onValueChange = { text = it.take(40) }, singleLine = true,
                    textStyle = TextStyle(color = Color(0xFFF0EBE5), fontSize = 20.sp),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp)).padding(14.dp).focusRequester(focus)
                        .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyUp && (e.key == Key.Enter || e.key == Key.DirectionCenter)) { save(); true } else false },
                )
            }
        }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus(); keyboard?.show() } }
    }
}

/** Hides an app from every section of Home. It stays installed; Quick settings → Hidden apps brings it back. */
internal fun hideApp(ctx: Context, pkg: String) {
    val hidden = (ConfigStore.config.value.hidden + pkg).sorted()
    ConfigStore.update(ctx, JSONObject().put("hidden", org.json.JSONArray(hidden)))
}

/** The apps hidden from Home, each one OK away from coming back. */
@Composable
internal fun HiddenAppsDialog(accent: Color, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val cfg by ConfigStore.config.collectAsState()
    val pm = ctx.packageManager
    // Label and icon of each hidden app that is still installed, sorted by name.
    val apps = remember(cfg.hidden) {
        cfg.hidden.mapNotNull { p ->
            runCatching {
                val ai = pm.getApplicationInfo(p, 0)
                Triple(p, pm.getApplicationLabel(ai).toString(), pm.getApplicationIcon(ai).toBitmap(64, 64).asImageBitmap())
            }.getOrNull()
        }.sortedBy { it.second.lowercase() }
    }
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
            Column(Modifier.width(520.dp).background(Color(0xFF2D3A2E), RoundedCornerShape(16.dp)).padding(24.dp)) {
                Text(L("Hidden apps", "Скрытые приложения"), color = Color(0xFFF0EBE5), fontSize = 22.sp, fontWeight = FontWeight.Medium)
                Text(if (apps.isEmpty()) L("Nothing is hidden. Hold OK on an app (or press Menu) to hide it.", "Скрытых нет. Чтобы скрыть приложение, удерживайте на нём OK или нажмите «Меню».")
                     else L("OK puts the app back on Home.", "OK возвращает приложение на главный экран."),
                    color = Color(0xFFD7CFC4), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                    apps.forEachIndexed { i, (pkg, label, icon) ->
                        item(pkg) {
                            PanelRow(label, L("Show", "Вернуть"), null, accent, if (i == 0) Modifier.focusRequester(first) else Modifier, icon = icon) {
                                val rest = (ConfigStore.config.value.hidden - pkg).sorted()
                                ConfigStore.update(ctx, JSONObject().put("hidden", org.json.JSONArray(rest)))
                                if (rest.isEmpty()) onClose()
                            }
                        }
                    }
                }
            }
        }
        LaunchedEffect(apps.size) { runCatching { first.requestFocus() } }
    }
}
