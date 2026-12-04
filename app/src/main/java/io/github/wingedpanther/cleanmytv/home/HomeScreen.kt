package io.github.wingedpanther.cleanmytv.home

import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dehaze
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Thunderstorm
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.WbCloudy
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import androidx.compose.animation.core.animate
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

// CleanMyTV's dark world: warm off-white and sand text on the green-black ground.
private val TEXT = Color(0xFFF0EBE5)
private val MUTED = Color(0xFFD7CFC4)
private val TILE = Color(0xE62D3A2E)
private val TILE_FOCUSED = Color(0xFF3A4A3B)
private val TILE_SOLID = Color(0xFF2C392D)
/** Lift's dim on the tiles around focus, applied inside the tile's own draw. */
private val DIM = ColorFilter.tint(Color.Black.copy(alpha = 0.12f), BlendMode.SrcAtop)
private val GROUND = Color(0xFF1C2A1F)
private val PANEL = Color(0xFF2D3A2E)

// The desktop app's face, for the clock and date: tabular figures that don't jitter as the minutes turn.
private val CLOCK = FontFamily(Font(R.font.jetbrains_mono_light, FontWeight.Light), Font(R.font.jetbrains_mono_regular, FontWeight.Normal))

/** Text on an accent fill: the ground colour or off-white, whichever reads better on it. */
private fun onAccent(c: Color): Color = if (c.luminance() > 0.36f) GROUND else TEXT

/** Shades a ground-tinted scrim, so overlays keep the world's green-black instead of plain black. */
private fun scrim(alpha: Float) = GROUND.copy(alpha = alpha)

/** Under the idle screen's clock: clear at the top, darker towards the bottom where the clock sits. */
private val IDLE_SHADE = Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f))
/** How long the idle screen plays a living wallpaper before holding it still. */
private const val STILL_AFTER_MS = 60 * 60_000L

// A 1080p TV is 960x540 dp; 5% of each edge stays clear because some TVs crop it.
private val SAFE_X = 48.dp
private val SAFE_Y = 27.dp
private val GAP = 16.dp
// Room on each side of a row so a focused tile's glow, shadow and zoom aren't clipped.
private val BLEED = 22.dp

/**
 * The shelf's rows can sink to the bottom of the screen and leave the wallpaper open: the Home button does it
 * (from an app it comes back lowered; on Home it toggles), so does Up on the first row; Down, Back or focus
 * anywhere below the first row bring them up again. [homeTick] counts Home presses, so Home can put the
 * focus back on the first app.
 */
internal object HomeShelf {
    val lowered = mutableStateOf(false)
    val homeTick = androidx.compose.runtime.mutableIntStateOf(0)
    fun home(onHome: Boolean) { lowered.value = if (onHome) !lowered.value else true; homeTick.intValue++ }
    fun raise() { if (lowered.value) lowered.value = false }
}

/** Everything the layouts draw, worked out once from the apps on the TV and the settings. */
private class Home(all: List<TvApp>, val cfg: HomeConfig, recentPkgs: List<String> = emptyList()) {
    // "Hide locked apps": they stay out of every section, and only open from elsewhere with the PIN.
    private val apps = if (cfg.lockOn && cfg.lockShow == "hide") all.filter { it.pkg !in cfg.lockApps } else all
    private val byPkg = apps.associateBy { it.pkg }
    val shown = arrange(apps, cfg)
    private val inFolders = cfg.folders.flatMap { it.apps }.toSet()
    /** Phone apps with no TV banner, in their own folder when the owner asks (#3). Apps they placed stay put. */
    private val other = if (cfg.otherApps) shown.filter { !it.banner && it.pkg !in inFolders } else emptyList()
    val dock = shown.filter { it.pkg !in inFolders && it !in other }.take(cfg.dockSize)
    val grid = shown.filter { it.pkg !in inFolders && it !in dock && it !in other }
    val rows = cfg.rows.map { g -> g.name to g.apps.mapNotNull { byPkg[it] }.filter { it.pkg !in cfg.hidden } }.filter { it.second.isNotEmpty() }
    /** Apps opened from Home lately, newest first (Recent). */
    val recent = recentPkgs.mapNotNull { byPkg[it] }.filter { it.pkg !in cfg.hidden }.take(6)
    val folders = (cfg.folders.map { g -> g.name to g.apps.mapNotNull { byPkg[it] } } + listOf(L("Other apps", "Другие приложения") to other)).filter { it.second.isNotEmpty() }
    /** The tile that takes focus when Home opens, as "<section>:<package>" (an app can sit in two sections). */
    val first: String? = cfg.sections.firstNotNullOfOrNull { s ->
        when (s) {
            "dock" -> dock.firstOrNull()?.let { "dock:${it.pkg}" }
            "rows" -> rows.firstOrNull()?.second?.firstOrNull()?.let { "row0:${it.pkg}" }
            "grid" -> grid.firstOrNull()?.let { "grid:${it.pkg}" }
            else -> null
        }
    }
}

@Composable
fun HomeScreen(visualiser: Visualiser, appsVersion: Int, open: androidx.compose.runtime.MutableState<String?>) {
    val ctx = LocalContext.current
    val cfg by ConfigStore.config.collectAsState()
    val wallVersion by ConfigStore.wallpaperVersion.collectAsState()
    var apps by remember { mutableStateOf<List<TvApp>>(emptyList()) }
    var inputs by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    val glyphs = cfg.iconStyle != "banner"
    LaunchedEffect(appsVersion, glyphs) {
        apps = withContext(Dispatchers.Default) { loadApps(ctx, glyphs) }
        inputs = withContext(Dispatchers.Default) { tvInputs(ctx) }
    }
    // Animations off in the TV's settings (or from CleanMyTV): Home stops moving too.
    var motion by remember { mutableStateOf(true) }
    LaunchedEffect(appsVersion) {
        motion = runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) > 0f
    }
    var wallpaper by remember { mutableStateOf<ImageBitmap?>(null) }
    val intro = remember { Animatable(1f) }
    var wallSeen by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(wallVersion) {
        wallpaper = withContext(Dispatchers.IO) {
            val f = ConfigStore.wallpaper(ctx)
            if (f.exists()) runCatching { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull() else null
        }
        // A new wallpaper, not the one Home opened with, comes in like a sunrise.
        val fresh = wallSeen != null && wallSeen != wallVersion
        wallSeen = wallVersion
        if (fresh && wallpaper != null && cfg.intro && motion) { intro.snapTo(0f); intro.animateTo(1f, tween(1800, easing = FastOutSlowInEasing)) }
    }
    // Slideshow: a new wallpaper every few minutes while Home is open, from the owner's pictures or the theme's.
    LaunchedEffect(cfg.slideMinutes, cfg.slideFrom) {
        if (cfg.slideMinutes <= 0) return@LaunchedEffect
        while (true) {
            delay(cfg.slideMinutes * 60_000L)
            withContext(Dispatchers.IO) { runCatching { if (cfg.slideFrom == "theme") ThemePack.next(ctx) else Slides.next(ctx) } }
        }
    }
    val fireVersion by Fire.version.collectAsState()
    val fireWall = cfg.fireWall && remember(fireVersion) { Fire.ready(ctx) }
    // Idle screen: no button pressed for cfg.idleMinutes, and nothing open over Home. Any button wakes it,
    // and that press only wakes it, so it can't open the app that happens to have focus.
    var idle by remember { mutableStateOf(false) }
    // The last button press, kept out of Compose state: as state, every press recomposed the whole screen.
    val lastPress = remember { longArrayOf(System.currentTimeMillis()) }
    var swallowUp by remember { mutableStateOf(false) }
    LaunchedEffect(appsVersion) { idle = false; lastPress[0] = System.currentTimeMillis() } // Home came back into view

    LaunchedEffect(cfg.vizBars, cfg.vizSensitivity, cfg.visualiser, idle) {
        visualiser.bars = cfg.vizBars
        visualiser.sensitivity = cfg.vizSensitivity / 100f
        if (cfg.visualiser && !idle) visualiser.start(ctx) else visualiser.stop()
    }

    val track by NowPlaying.track.collectAsState()
    var weather by remember { mutableStateOf<WeatherNow?>(null) }
    LaunchedEffect(cfg.weatherPlace, cfg.weatherLat, cfg.weatherLon, cfg.weatherUnit) {
        weather = null
        if (cfg.weatherPlace.isBlank()) return@LaunchedEffect
        // A failed refresh keeps the last reading; the next try is in 30 minutes, or 2 if there's none yet.
        while (true) {
            Weather.fetch(cfg)?.let { weather = it }
            delay(if (weather == null) 2 * 60_000L else 30 * 60_000L)
        }
    }

    val recentPkgs by remember { Recent.load(ctx); Recent.list }.collectAsState()
    val home = remember(apps, cfg, recentPkgs) { Home(apps, cfg, recentPkgs) }
    val accent = Color(cfg.accent)
    // Quick-settings icons this TV can actually open; Inputs only on TVs that have inputs.
    val all = remember { quickActions() }
    // App shortcuts use the app's icon; a TV app's banner is too wide for the round button.
    val quickPkgs = cfg.quick.mapNotNull { HomeConfig.quickApp(it) }
    var quickIcons by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
    // Keyed on the app list, not on every return to Home: the list only changes when an app does.
    LaunchedEffect(apps, quickPkgs) {
        quickIcons = withContext(Dispatchers.IO) {
            quickPkgs.mapNotNull { p ->
                runCatching { p to ctx.packageManager.getApplicationIcon(p).toBitmap(96, 96).asImageBitmap() }.getOrNull()
            }.toMap()
        }
    }
    // Worked out once per change, not on every recomposition: canOpen asks the package manager.
    val quick = remember(cfg.quick, apps, inputs, quickIcons) {
        val byPkg = apps.associateBy { it.pkg }
        cfg.quick.mapNotNull { id ->
            HomeConfig.quickApp(id)?.let { p -> byPkg[p]?.let { appAction(it, quickIcons[p]) } } ?: all[id]
        }.filter { canOpen(ctx, it, inputs.isNotEmpty()) }
    }
    var openFolder by remember { mutableStateOf<Pair<String, List<TvApp>>?>(null) }
    var menuFor by remember { mutableStateOf<TvApp?>(null) }
    // Move mode: the app being moved with the arrows, focus following it as it goes.
    var moving by remember { mutableStateOf<String?>(null) }
    val moveFocus = remember { FocusRequester() }
    var showInputs by remember { mutableStateOf(false) }
    var showPanel by remember { mutableStateOf(false) }
    var showThemes by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var showRunning by remember { mutableStateOf(false) }
    var panelPin by remember { mutableStateOf(false) }
    val openPanel = { if (Lock.needsPin(ctx, Lock.PANEL)) panelPin = true else showPanel = true }
    // Sleeps until the idle deadline, then looks at when the last button was pressed.
    LaunchedEffect(idle, cfg.idleMinutes, openFolder, showInputs, showPanel, showThemes, menuFor, moving) {
        if (idle || cfg.idleMinutes == 0 || openFolder != null || showInputs || showPanel || showThemes || menuFor != null || moving != null) return@LaunchedEffect
        val since = System.currentTimeMillis()
        val limit = cfg.idleMinutes * 60_000L
        while (true) {
            val quiet = System.currentTimeMillis() - maxOf(lastPress[0], since)
            if (quiet >= limit) break
            delay(limit - quiet)
        }
        idle = true
    }
    val shown by animateFloatAsState(if (idle) 0f else 1f, tween(if (idle) 1200 else 250), label = "idle")
    // An hour into the idle screen nobody is watching: the living wallpaper holds still, and the box cools.
    var still by remember { mutableStateOf(false) }
    LaunchedEffect(idle) { still = false; if (idle) { delay(STILL_AFTER_MS); still = true } }
    LaunchedEffect(open.value) {
        when (open.value) {
            "inputs" -> showInputs = true
            "panel" -> openPanel()
            "themes" -> showThemes = true
            "running" -> showRunning = true
            "fireplace" -> runCatching { ctx.startActivity(android.content.Intent(ctx, FireplaceActivity::class.java)) }
        }
        open.value = null
    }
    val onQuick: (QuickAction) -> Unit = { a ->
        if (a.id == "inputs") showInputs = true
        else if (a.id == "panel") openPanel()
        else if (a.id == "themes") showThemes = true
        else if (a.id == "running") showRunning = true
        else if (a.id == "fireplace") runCatching { ctx.startActivity(android.content.Intent(ctx, FireplaceActivity::class.java)) }
        else if (a.id == "music") ConfigStore.update(ctx, org.json.JSONObject().put("visualiser", !cfg.visualiser))
        else resolve(ctx, a)?.let { i -> runCatching { ctx.startActivity(i) }.onFailure { Log.w(TAG, "${a.id}: $it") } }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(home.first, cfg.layout) { if (home.first != null) runCatching { first.requestFocus() } }
    // Home pressed: focus back on the first app. Watched in an effect, not read here: read here, every press
    // recomposed this whole screen, and on the A95X that was part of the stall going down from All apps.
    val hasFirst = androidx.compose.runtime.rememberUpdatedState(home.first != null)
    LaunchedEffect(Unit) {
        snapshotFlow { HomeShelf.homeTick.intValue }.collect { t -> if (t > 0 && hasFirst.value) runCatching { first.requestFocus() } }
    }
    // The focused app's colour lives in a holder only FollowTint reads, so a focus move recomposes the
    // tint alone and not the whole screen (it used to, even with the tint off).
    val focusTint = remember { mutableStateOf<Color?>(null) }
    val ui = remember(cfg, accent, home.first, track, weather, motion, moving) {
        Ui(cfg, accent, first, home.first, onFolder = { openFolder = it }, track = track, weather = weather,
            onFocusApp = if (cfg.followColour) { a -> focusTint.value = a.colour?.let { Color(it) } } else NO_APP, motion = motion,
            onMenu = { menuFor = it }, moving = moving, moveFocus = moveFocus)
    }
    // After every step the tile is a new one in a new place: focus goes back onto it.
    LaunchedEffect(moving, cfg.order) {
        if (moving == null) return@LaunchedEffect
        withFrameNanos { }
        runCatching { moveFocus.requestFocus() }
    }
    val homeNow = androidx.compose.runtime.rememberUpdatedState(home)

    // The colour, wallpaper, dim and shades as one opaque bitmap (Backdrop.kt). The layers are drawn one
    // by one instead behind the fireplace, during the sunrise, and while Home fades to the idle clock.
    var screen by remember { mutableStateOf(IntSize.Zero) }
    // A living wallpaper (a video loop) takes the place of the picture; the fireplace wins over both.
    val live = remember(cfg.liveWall, fireWall) { if (fireWall || cfg.liveWall.isEmpty()) null else LiveWall.file(ctx, cfg.liveWall) }
    val liveStrip = remember(live, cfg.wallpaperDim, cfg.layout, screen.height) {
        if (live == null || screen.height <= 0) null else liveShade(cfg.wallpaperDim, Color.Black, cfg.layout, screen.height.toFloat())
    }
    // Over a picture or a video the shades are black: they may only darken. The ground's green, lighter than
    // the night sky of the space pictures, used to glow at the top and bottom of them. Classic keeps its green.
    val baked = rememberBackdrop(cfg, wallpaper, enabled = !fireWall && live == null, size = screen, ground = if (wallpaper != null) Color.Black else GROUND)
    val useBaked = baked != null && shown >= 1f && intro.value >= 1f
    val onKey = remember {
        { e: androidx.compose.ui.input.key.KeyEvent ->
            lastPress[0] = System.currentTimeMillis()
            if (e.type == KeyEventType.KeyDown) Motion.seen(e.key)
            val mv = moving
            when {
                // Move mode takes every button: arrows move the app, OK, Back or Menu put it down.
                mv != null && e.type == KeyEventType.KeyDown -> {
                    when (e.key) {
                        Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> moveApp(ctx, homeNow.value, mv, e.key)
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Back, Key.Menu, Key.Escape -> moving = null
                        else -> {}
                    }
                    true
                }
                mv != null -> true
                idle && e.type == KeyEventType.KeyDown -> { idle = false; swallowUp = true; true }
                HomeShelf.lowered.value && e.key == Key.Back && e.type == KeyEventType.KeyDown -> { HomeShelf.raise(); true }
                swallowUp && e.type == KeyEventType.KeyUp -> { swallowUp = false; true }
                else -> false
            }
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { screen = it }.onPreviewKeyEvent(onKey)) {
        if (live != null) {
            // Nothing opaque may be drawn over it: the video shows through Home's window.
            LiveWallpaper(live, still, Modifier.fillMaxSize())
            // The idle screen shows the video bright: the dim and the shades go with the tiles.
            liveStrip?.let { if (shown >= 1f) LiveShadeLayer(it) else Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown }) { LiveShadeLayer(it) } }
        } else if (useBaked) {
            // A picture lies under the window as a plane of its own; a gradient is a cheap strip in it.
            val b = baked!!
            if (b is Backdrop.Picture) BackdropSurface(b) else BackdropLayer(b)
        } else {
            Box(Modifier.fillMaxSize().background(Color(cfg.background)))
            if (fireWall) {
                FireWallpaper(cfg, motion)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = cfg.wallpaperDim / 100f)))
            } else wallpaper?.let {
                Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = cfg.wallpaperDim / 100f)))
            }
        }
        if (intro.value < 1f) Sunrise(intro.value)
        // The focused app's colour washes in from the top; the wallpaper still shows through.
        if (cfg.followColour) FollowTint(focusTint)
        CompositionLocalProvider(LocalBackdrop provides if (useBaked) baked else null) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown }) {
                // The living wallpaper's strip already holds the scrim and the shades.
                if (!useBaked && live == null) {
                    // Rows sit over the lower half of the photo; a ground-tinted shade keeps their names readable.
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(SCRIM_FROM to Color.Transparent, 1f to scrim(SCRIM_ALPHA))))
                    LayoutShade(cfg.layout)
                }
                when (cfg.layout) {
                    "split" -> SplitLayout(home, ui, quick, onQuick)
                    "rail" -> RailLayout(home, ui, quick, onQuick)
                    else -> ShelfLayout(home, ui, quick, onQuick)
                }
                if (cfg.visualiser) Bars(visualiser, cfg, accent, Modifier.align(Alignment.BottomCenter).fillMaxWidth())
            }
        }
        if (shown < 1f) {
            // Just enough shade low down for the clock to read over a bright picture.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - shown }.background(IDLE_SHADE))
            IdleClock(ui, Modifier.align(Alignment.BottomStart).graphicsLayer { alpha = 1f - shown })
        }
        if (moving != null) MoveHint(accent, Modifier.align(Alignment.BottomCenter))
    }

    openFolder?.let { (name, list) -> FolderOverlay(name, list, ui) { openFolder = null } }
    menuFor?.let { m ->
        val movable = m.pkg in home.dock.map { it.pkg } || m.pkg in home.grid.map { it.pkg }
        AppMenu(m, ui, onMove = if (movable) ({ moving = m.pkg }) else null) { menuFor = null }
    }
    if (showInputs) InputsOverlay(inputs, ui) { showInputs = false }
    if (showPanel) SettingsPanel(accent, onThemes = { showPanel = false; showThemes = true }, onName = { showPanel = false; editName = true },
        onHidden = { showPanel = false; showHidden = true }, onOpenApps = { showPanel = false; showRunning = true }) { showPanel = false }
    if (editName) NameDialog(accent) { editName = false }
    if (showHidden) HiddenAppsDialog(accent) { showHidden = false }
    if (showRunning) OpenAppsDialog(accent) { showRunning = false }
    if (showThemes) ThemeCarousel(accent) { showThemes = false }
    if (panelPin) Dialog(onDismissRequest = { panelPin = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PinPad(L("Enter the PIN for Quick settings", "Введите PIN для быстрых настроек"), Lock.PANEL, accent) { panelPin = false; showPanel = true }
    }
}

/** onFocusApp when nothing follows focus: one shared lambda, so the Ui it sits in stays equal. */
private val NO_APP: (TvApp) -> Unit = {}

/** The focused app's colour from the top. Reads the holder and the animation in the draw phase only. */
@Composable
private fun FollowTint(target: androidx.compose.runtime.State<Color?>) {
    val tint by animateColorAsState(target.value ?: Color.Transparent, tween(600), label = "tint")
    Box(Modifier.fillMaxSize().drawBehind {
        drawRect(Brush.verticalGradient(listOf(tint.copy(alpha = tint.alpha * 0.5f), Color.Transparent)))
    })
}

/** The layout's own shade, when the backdrop isn't baked. The rail draws its shade on the rail itself. */
@Composable
private fun LayoutShade(layout: String) {
    when (layout) {
        "split" -> Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(scrim(0.7f), Color.Transparent), endX = SPLIT_SHADE_PX)))
        "rail" -> {}
        else -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(scrim(0.6f), Color.Transparent), endY = SHELF_SHADE_PX)))
    }
}

/**
 * The fireplace behind Home, in place of the picture. It plays while Home is on screen and holds still while
 * an app is open, or when the TV's animations are off. Silent unless the owner turned its sound on.
 */
@Composable
private fun FireWallpaper(cfg: HomeConfig, motion: Boolean) {
    val ctx = LocalContext.current
    val owner = ctx as? androidx.activity.ComponentActivity
    var resumed by remember { mutableStateOf(owner?.lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) ?: true) }
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumed = true
            if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) resumed = false
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }
    val volume = if (cfg.fireWallSound) cfg.fireVolume / 100f else 0f
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { FireView(it) { if (ConfigStore.config.value.fireWallSound) ConfigStore.config.value.fireVolume / 100f else 0f } },
        modifier = Modifier.fillMaxSize(),
        update = { v -> v.setVolume(volume); v.play(resumed && motion) },
        onRelease = { it.release() },
    )
}

/**
 * A new wallpaper's entrance: the picture starts in a cool, dim twilight, the light arrives from the top
 * down, and a soft band of light crosses it once. [p] runs from 0 to 1.
 */
@Composable
private fun Sunrise(p: Float) {
    Box(Modifier.fillMaxSize().drawWithContent {
        val dusk = Color(0xFF0A1424)
        val edge = -0.25f + p * 1.5f
        val a = (edge - 0.3f).coerceIn(0f, 0.999f)
        val b = edge.coerceIn(a + 0.001f, 1f)
        drawRect(Brush.verticalGradient(a to dusk.copy(alpha = 0f), b to dusk.copy(alpha = 0.92f), 1f to dusk.copy(alpha = 0.92f)))
        drawRect(dusk.copy(alpha = 0.35f * (1f - p)))
        val w = size.width
        val x = -w * 0.6f + p * w * 1.8f
        val glow = kotlin.math.sin(p * Math.PI).toFloat() * 0.16f
        drawRect(Brush.linearGradient(0f to Color.Transparent, 0.5f to Color.White.copy(alpha = glow), 1f to Color.Transparent,
            start = Offset(x, 0f), end = Offset(x + w * 0.35f, size.height)))
    })
}

/** What every tile and section needs to know. */
private class Ui(
    val cfg: HomeConfig,
    val accent: Color,
    val focus: FocusRequester,
    val focusKey: String?,
    val onFolder: (Pair<String, List<TvApp>>) -> Unit,
    val track: Track? = null,
    val weather: WeatherNow? = null,
    val onFocusApp: (TvApp) -> Unit = {},
    /** False when the TV's animations are off: tiles still lift, without springs, tilt or sheen. */
    val motion: Boolean = true,
    /** OK held on an app: its menu (open, app info, uninstall). */
    val onMenu: (TvApp) -> Unit = {},
    /** The app being moved, and where focus goes after each step. */
    val moving: String? = null,
    val moveFocus: FocusRequester? = null,
) {
    /** Banners are always wide; the icon styles take the chosen shape. */
    val shape: String = if (cfg.iconStyle == "banner") "wide" else cfg.tileShape
    fun focusFor(section: String, app: TvApp): Modifier = when {
        moving == app.pkg && moveFocus != null && (section == "dock" || section == "grid") -> Modifier.focusRequester(moveFocus)
        "$section:${app.pkg}" == focusKey -> Modifier.focusRequester(focus)
        else -> Modifier
    }
}

// ---- Layouts --------------------------------------------------------------------------------------

/** Shelf: a slim top bar, open wallpaper above the apps, the sections below. */
@Composable
private fun ShelfLayout(home: Home, ui: Ui, quick: List<QuickAction>, onQuick: (QuickAction) -> Unit) {
    val cfg = ui.cfg
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val open = maxHeight * (cfg.topSpace / 100f)
        // Lowered: the whole list slides down (a layer move, nothing re-laid out) until the first row sits on
        // the bottom edge of the safe area.
        val lowered by HomeShelf.lowered
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        val scroll = androidx.compose.foundation.rememberScrollState()
        // Where the first row ends with the shelf up and still. It is only taken at rest: taken while the shelf
        // moved, it fed the moving position back into the target, and the slide restarted from a standstill
        // every few frames (it stuttered, and even stepped back).
        val firstBottom = remember { floatArrayOf(0f) }
        val screenPx = constraints.maxHeight.toFloat()
        val margin = with(androidx.compose.ui.platform.LocalDensity.current) { (SAFE_Y + 8.dp).toPx() }
        // Read only in the layer below, so the slide redraws one layer and recomposes nothing.
        val sink = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(lowered, screenPx) {
            if (lowered) {
                if (list.layoutInfo.totalItemsCount > 0) {
                    // A long home in a lazy list: back to the top, and placed there, before measuring the way down.
                    // (Only the list on screen: one never laid out waits for its first layout, forever.)
                    runCatching { list.scrollToItem(0) }
                    repeat(3) { if (firstBottom[0] <= 0f || it == 0) withFrameNanos { } }
                } else repeat(3) { if (firstBottom[0] <= 0f) withFrameNanos { } } // a fresh start: not placed yet
                val bottom = firstBottom[0]
                if (bottom <= 0f) return@LaunchedEffect
                val target = (screenPx - margin - bottom).coerceAtLeast(0f)
                // Going down from All apps the rows scroll back to the top while they sink, in step, so they
                // travel in one slide from where they were to the bottom. (They used to jump to the top, stand
                // still for a few frames and only then slide down: it looked like a freeze.) A longer way takes
                // a little longer, not twice as long.
                val off = scroll.value.toFloat()
                val ms = (420 * kotlin.math.sqrt(((target + off) / target.coerceAtLeast(1f)).coerceIn(1f, 2.5f))).toInt()
                val spec = tween<Float>(ms, easing = FastOutSlowInEasing)
                coroutineScope {
                    launch { sink.animateTo(target, spec) }
                    // Ahead of the focus moving to the first app, which would stop short at the row's top edge.
                    if (off > 0f) launch {
                        runCatching {
                            scroll.scroll(androidx.compose.foundation.MutatePriority.PreventUserInput) {
                                var at = off
                                animate(off, 0f, animationSpec = spec) { v, _ -> scrollBy(v - at); at = v }
                            }
                        }
                    }
                }
            } else sink.animateTo(0f, tween(420, easing = FastOutSlowInEasing))
        }
        // The top fade goes as the shelf leaves and comes back once it is up again: two changes per slide.
        val up by remember { androidx.compose.runtime.derivedStateOf { sink.value == 0f && !sink.isRunning } }
        Column(Modifier.fillMaxSize()) {
            // Greeting on the left; on the right the clock, the date, and the quick-settings icons under them.
            Row(Modifier.fillMaxWidth().padding(start = SAFE_X, end = SAFE_X, top = SAFE_Y), verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 4.dp)) { Greeting(cfg, 20.sp) }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Clock(cfg, 26.sp, 12.sp, Alignment.End)
                    WeatherLine(ui, 13.sp, Modifier.padding(top = 4.dp))
                    if (cfg.stats) StatsLine(TEXT.copy(alpha = 0.85f), 12.sp, Modifier.padding(top = 4.dp))
                    if (quick.isNotEmpty()) {
                        if (cfg.clock != "off") Spacer(Modifier.height(10.dp))
                        // Room under the icons for the focused one's zoom and glow: the rows' top fade starts
                        // right below this bar and used to cut the bottom of the focused circle off.
                        Row(Modifier.focusGroup().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { quick.forEach { QuickButton(it, ui, onQuick) } }
                    }
                }
            }
            // Kept the same between slides, so a slide's start and end don't recompose the rows: the move is
            // the layer's offset, the fade its own layer's alpha, both read when drawing.
            val moved = remember { Modifier.fillMaxSize().graphicsLayer { translationY = sink.value } }
            val fadeOn = remember { { up && !HomeShelf.lowered.value } }
            // Taken only with the rows scrolled to the top, where they are when the shelf goes down: taken with
            // All apps in view, the row's bottom was higher and the shelf stopped short of the bottom.
            val onFirst = remember {
                { bottom: Float ->
                    val atTop = scroll.value == 0 && list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0
                    if (atTop && sink.value == 0f && !sink.isRunning) firstBottom[0] = bottom
                }
            }
            Sections(home, ui, moved, PaddingValues(start = SAFE_X - BLEED, end = SAFE_X - BLEED, top = open, bottom = 96.dp),
                dockWidth = 200.dp, list = list, scroll = scroll, fade = fadeOn, onFirstRow = onFirst)
        }
    }
}

/** Split: the time, greeting and quick settings hold the left third; the apps scroll on the right. */
@Composable
private fun SplitLayout(home: Home, ui: Ui, quick: List<QuickAction>, onQuick: (QuickAction) -> Unit) {
    val cfg = ui.cfg
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth(0.32f).fillMaxHeight().padding(start = SAFE_X, top = SAFE_Y + 24.dp, bottom = SAFE_Y + 48.dp)) {
            // 46 sp keeps "12:51 PM" on one line in the left third; 12-hour time is the widest.
            Clock(cfg, 46.sp, 15.sp, Alignment.Start)
            WeatherLine(ui, 15.sp, Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(14.dp))
            Greeting(cfg, 18.sp)
            Spacer(Modifier.weight(1f))
            Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) { quick.forEach { QuickRow(it, ui, onQuick, expanded = true) } }
        }
        Sections(home, ui, Modifier.fillMaxSize(), PaddingValues(start = 0.dp, end = SAFE_X - BLEED, top = SAFE_Y + 12.dp, bottom = 96.dp), dockWidth = 168.dp)
    }
}

/** Rail: icons down the left edge that widen with labels when focus moves onto them. */
@Composable
private fun RailLayout(home: Home, ui: Ui, quick: List<QuickAction>, onQuick: (QuickAction) -> Unit) {
    val cfg = ui.cfg
    var railFocused by remember { mutableStateOf(false) }
    // Icons start at the 48 dp safe edge; only the rail's shade runs to the screen edge.
    val railW by animateDpAsState(if (railFocused) 260.dp else SAFE_X + 56.dp, tween(220), label = "rail")
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.width(railW).fillMaxHeight()
                .background(Brush.horizontalGradient(listOf(scrim(if (railFocused) 0.92f else 0.6f), scrim(if (railFocused) 0.75f else 0.1f))))
                .padding(start = SAFE_X - 4.dp, top = SAFE_Y + 8.dp, end = 8.dp)
                .onFocusChanged { railFocused = it.hasFocus }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quick.forEach { QuickRow(it, ui, onQuick, expanded = railFocused) }
            if (home.folders.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                home.folders.forEach { f ->
                    RailItem(Icons.Outlined.Folder, f.first, ui, railFocused) { ui.onFolder(f) }
                }
            }
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = SAFE_X, top = SAFE_Y), verticalAlignment = Alignment.CenterVertically) {
                Greeting(cfg, 20.sp)
                Spacer(Modifier.weight(1f))
                WeatherLine(ui, 13.sp, Modifier.padding(end = 18.dp))
                Clock(cfg, 26.sp, 12.sp, Alignment.End)
            }
            Sections(home, ui, Modifier.fillMaxSize(), PaddingValues(start = 24.dp - BLEED, end = SAFE_X - BLEED, top = 20.dp, bottom = 96.dp), dockWidth = 196.dp, showFolders = false)
        }
    }
}

// ---- Sections -------------------------------------------------------------------------------------

@Composable
private fun Sections(home: Home, ui: Ui, modifier: Modifier, padding: PaddingValues, dockWidth: Dp, showFolders: Boolean = true,
                     list: androidx.compose.foundation.lazy.LazyListState? = null, scroll: androidx.compose.foundation.ScrollState? = null,
                     fade: () -> Boolean = ALWAYS, onFirstRow: ((Float) -> Unit)? = null) {
    val cfg = ui.cfg
    BoxWithConstraints(modifier) {
        val inner = maxWidth - padding.calcHorizontal() - BLEED * 2
        val gridW: Dp = (inner - GAP * (cfg.columns - 1)) / cfg.columns
        // The default dock fits the screen; a bigger dock size scrolls sideways instead of shrinking past this.
        val n = home.dock.size.coerceIn(1, 5)
        val dockW: Dp = minOf(dockWidth * (cfg.dockScale / 100f), (inner - GAP * (n - 1)) / n)
        // The first row can lower the shelf (Up) and raise it (Down); focus anywhere else raises it.
        val firstKey = cfg.sections.firstOrNull { (it == "dock" && home.dock.isNotEmpty()) || (it == "recent" && home.recent.size >= 2) }
        val firstRow = if (onFirstRow == null) Modifier else Modifier
            .onGloballyPositioned { c: androidx.compose.ui.layout.LayoutCoordinates -> onFirstRow(c.boundsInRoot().bottom) }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionUp -> if (!HomeShelf.lowered.value) { HomeShelf.lowered.value = true; true } else false
                    Key.DirectionDown -> if (HomeShelf.lowered.value) { HomeShelf.raise(); true } else false
                    else -> false
                }
            }
        val below = if (onFirstRow == null) Modifier else Modifier.onFocusChanged { if (it.hasFocus) HomeShelf.raise() }
        fun rowMod(key: String) = if (key == firstKey) firstRow else below
        // Home's parts in order, each under a stable key.
        val parts = buildList<Pair<String, @Composable () -> Unit>> {
            fun part(key: String, content: @Composable () -> Unit) { add(key to content) }
            for (s in cfg.sections) when (s) {
                "nowplaying" -> ui.track?.let { t -> part("nowplaying") { NowPlayingCard(t, ui) } }
                "dock" -> if (home.dock.isNotEmpty()) part("dock") {
                    Box(rowMod("dock")) { TileRow("dock", home.dock, ui, dockW, big = true) }
                }
                "recent" -> if (home.recent.size >= 2) {
                    part("recent-title") { SectionTitle(L("Recent", "Недавние")) }
                    part("recent") { Box(rowMod("recent")) { TileRow("recent", home.recent, ui, 148.dp * (cfg.tileScale / 100f), big = false) } }
                }
                "rows" -> home.rows.forEachIndexed { i, (name, list) ->
                    part("row$i-title") { SectionTitle(name) }
                    part("row$i") { Box(below) { TileRow("row$i", list, ui, 148.dp * (cfg.tileScale / 100f), big = false) } }
                }
                "folders" -> if (showFolders && home.folders.isNotEmpty()) {
                    part("folders-title") { SectionTitle(L("Folders", "Папки")) }
                    part("folders") {
                        LazyRow(below, horizontalArrangement = Arrangement.spacedBy(GAP), contentPadding = PaddingValues(horizontal = BLEED, vertical = 16.dp)) {
                            items(home.folders, key = { it.first }) { f -> FolderTile(f, ui, Modifier.width(148.dp * (cfg.tileScale / 100f))) }
                        }
                    }
                }
                "grid" -> if (home.grid.isNotEmpty()) addAll(gridParts(home, ui, gridW, below))
            }
        }
        // A home of a few dozen apps is built and drawn whole, once: scrolling then only moves what is drawn.
        // Built lazily, each part was made and drawn for the first time as it came into view, and on the
        // A95X going down into All apps froze for two frames of 60-110 ms. Many apps keep the lazy list.
        val tiles = home.dock.size + home.recent.size + home.rows.sumOf { it.second.size } + home.grid.size
        if (tiles <= ALL_AT_ONCE) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll ?: androidx.compose.foundation.rememberScrollState()).padding(padding)) {
                for ((k, content) in parts) androidx.compose.runtime.key(k) { content() }
            }
        } else LazyColumn(Modifier.fillMaxSize(), state = list ?: androidx.compose.foundation.lazy.rememberLazyListState(), contentPadding = padding) {
            for ((k, content) in parts) item(k) { content() }
        }
        // Rows scrolling up fade out over the top 28 dp instead of being sliced by a hard edge.
        // Not while the shelf is lowered: the fade would hang over the open wallpaper.
        TopFade(Modifier.fillMaxWidth().height(28.dp).graphicsLayer { alpha = if (fade()) 1f else 0f })
    }
}

/** fade for the layouts whose rows never slide away. */
private val ALWAYS: () -> Boolean = { true }

private fun PaddingValues.calcHorizontal(): Dp =
    calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr) + calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)

/** All apps: its title and one part per row of the grid. */
private fun gridParts(home: Home, ui: Ui, w: Dp, rowModifier: Modifier = Modifier): List<Pair<String, @Composable () -> Unit>> {
    val label = if (home.dock.isEmpty() && home.rows.isEmpty()) L("Apps", "Приложения") else L("All apps", "Все приложения")
    val title: @Composable () -> Unit = { SectionTitle(label) }
    return listOf("grid-title" to title) + home.grid.chunked(ui.cfg.columns).mapIndexed { i, row ->
        val content: @Composable () -> Unit = {
            Row(rowModifier.padding(horizontal = BLEED, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                for (app in row) Tile("grid", app, ui, Modifier.width(w), big = false)
            }
        }
        "grid$i" to content
    }
}

/** Up to this many tiles, Home's sections are built whole rather than as a lazy list. */
private const val ALL_AT_ONCE = 60

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = TEXT, fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = BLEED, top = 12.dp))
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun TileRow(section: String, list: List<TvApp>, ui: Ui, w: Dp, big: Boolean) {
    val row = @Composable {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(GAP), contentPadding = PaddingValues(horizontal = BLEED, vertical = 16.dp)) {
            val tw = if (ui.shape == "wide") w else w * 0.72f
            items(list, key = { it.pkg }) { app -> Tile(section, app, ui, Modifier.width(tw), big) }
        }
    }
    if (ui.cfg.pinFocus) CompositionLocalProvider(LocalBringIntoViewSpec provides PINNED) { row() } else row()
}

// ---- Tiles ----------------------------------------------------------------------------------------

/** [lifted]: the caller zooms the tile itself with [lift], so the surface doesn't. */
@Composable
private fun focusStyle(ui: Ui, shape: Shape, zoom: Float = 1.08f, lifted: Boolean = false) = Triple(
    ClickableSurfaceDefaults.scale(focusedScale = if (ui.cfg.focus == "none" || (lifted && ui.cfg.focus == "lift")) 1f else zoom),
    ClickableSurfaceDefaults.glow(
        // Lift lost its faint halo: a blurred outline every frame of the zoom, for a hint of colour.
        focusedGlow = if (ui.cfg.focus == "glow") Glow(ui.accent, 16.dp) else Glow.None
    ),
    ClickableSurfaceDefaults.border(
        focusedBorder = when (ui.cfg.focus) {
            "outline" -> Border(BorderStroke(3.dp, ui.accent), shape = shape)
            "glow" -> Border(BorderStroke(2.dp, TEXT), shape = shape) // a light ring that reads on any banner
            "lift" -> Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)), shape = shape)
            else -> Border.None
        }
    ),
)

/** The last D-pad move, for the tilt: -1 or 1 on one axis. */
private object Motion {
    var dx = 0
    var dy = 0
    fun seen(k: Key) {
        when (k) {
            Key.DirectionLeft -> { dx = -1; dy = 0 }
            Key.DirectionRight -> { dx = 1; dy = 0 }
            Key.DirectionUp -> { dx = 0; dy = -1 }
            Key.DirectionDown -> { dx = 0; dy = 1 }
            else -> {}
        }
    }
}

/** Lift: the tile springs up on a soft shadow and, with tilt on, leans toward the move and settles. */
@Composable
private fun Modifier.lift(ui: Ui, shape: Shape, focused: Boolean): Modifier {
    if (ui.cfg.focus != "lift") return this
    val scale by animateFloatAsState(if (focused) 1.09f else 1f, if (ui.motion) spring(dampingRatio = 0.62f, stiffness = 420f) else androidx.compose.animation.core.snap(), label = "lift")
    val lean = remember { Animatable(0f) }
    val leanX = remember { mutableStateOf(true) }
    LaunchedEffect(focused) {
        if (focused && ui.cfg.tilt && ui.motion && (Motion.dx != 0 || Motion.dy != 0)) {
            leanX.value = Motion.dx != 0
            lean.snapTo(if (Motion.dx != 0) Motion.dx * 4f else -Motion.dy * 4f)
            lean.animateTo(0f, tween(220))
        } else lean.snapTo(0f)
    }
    return zIndex(if (focused) 1f else 0f)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationY = -(scale - 1f) * 40f
            if (leanX.value) rotationY = lean.value else rotationX = lean.value
            cameraDistance = 12f * density
        }
        // A blurred shadow drawn once per tile size, instead of HWUI's elevation shadow worked out every frame.
        .drawBehind { if (focused) LiftShadow.draw(this, shape) }
}

/** Soft shadows under lifted tiles, one bitmap per tile size and shape, blurred once on the CPU. */
private object LiftShadow {
    private val cache = HashMap<String, Pair<ImageBitmap, Float>>()

    fun draw(scope: androidx.compose.ui.graphics.drawscope.DrawScope, shape: Shape) = with(scope) {
        val blur = 14.dp.toPx(); val dy = 7.dp.toPx(); val m = blur * 2 + dy
        val outline = shape.createOutline(size, layoutDirection, this)
        val key = "${size.width.toInt()}x${size.height.toInt()}:${shape.hashCode()}:${blur.toInt()}"
        val (img, margin) = cache.getOrPut(key) {
            val w = (size.width + 2 * m).toInt(); val h = (size.height + 2 * m).toInt()
            val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.argb(115, 0, 0, 0)
                maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
            c.translate(m, m + dy)
            when (outline) {
                is androidx.compose.ui.graphics.Outline.Rounded -> outline.roundRect.let { rr ->
                    c.drawRoundRect(rr.left, rr.top, rr.right, rr.bottom, rr.topLeftCornerRadius.x, rr.topLeftCornerRadius.y, p) }
                is androidx.compose.ui.graphics.Outline.Rectangle -> outline.rect.let { c.drawRect(it.left, it.top, it.right, it.bottom, p) }
                is androidx.compose.ui.graphics.Outline.Generic -> c.drawPath(outline.path.asAndroidPath(), p)
            }
            bmp.asImageBitmap() to m
        }
        drawImage(img, topLeft = Offset(-margin, -margin))
    }
}

/** Over a lifted tile: one sweep of light when focus lands, and a slight dim on the tiles around it. */
@Composable
private fun LiftLight(ui: Ui, focused: Boolean, dimsItself: Boolean = false, corner: androidx.compose.ui.geometry.CornerRadius? = null) {
    if (ui.cfg.focus != "lift") return
    val p = remember { Animatable(0f) }
    LaunchedEffect(focused) {
        p.snapTo(0f)
        if (focused && ui.motion) { delay(80); p.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
    }
    // A tile that is not clipped (corner set) dims itself in its own draw.
    if (!focused) { if (!dimsItself && corner == null) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.12f))) }
    // p is read in the draw phase only: the sweep redraws the tile without recomposing it.
    else Box(
        Modifier.fillMaxSize().drawWithContent {
            if (p.value !in 0.001f..0.999f) return@drawWithContent
            val w = size.width
            val x = -w * 0.8f + p.value * w * 1.6f
            drawRoundRect(
                Brush.linearGradient(
                    0f to Color.Transparent, 0.45f to Color.White.copy(alpha = 0.22f), 0.55f to Color.White.copy(alpha = 0.05f), 1f to Color.Transparent,
                    start = Offset(x, 0f), end = Offset(x + w * 0.6f, size.height * 0.4f)
                ),
                cornerRadius = corner ?: androidx.compose.ui.geometry.CornerRadius.Zero
            )
        }
    )
}

/** Keeps the focused tile one step in from the left; the row slides under it. */
@OptIn(ExperimentalFoundationApi::class)
private val PINNED = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - containerSize * 0.12f
}

@Composable
private fun Tile(section: String, app: TvApp, ui: Ui, size: Modifier, big: Boolean) {
    val ctx = LocalContext.current
    val shape = tileShape(ui.shape, big)
    val (scale, glow, border) = focusStyle(ui, shape, lifted = true)
    var focused by remember { mutableStateOf(false) }
    // With names on focus, the name keeps its room so the rows don't jump.
    val nameAlpha by animateFloatAsState(if (!ui.cfg.nameFocus || focused) 1f else 0f, tween(if (ui.motion) 200 else 0), label = "name")
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val held = remember { LongPress() }
    val wide = ui.shape == "wide"
    // In the grid and folders each slot keeps its width; a square tile sits in the middle of it.
    val inSlot = section == "grid" || section == "folder"
    val banner = ui.cfg.iconStyle == "banner"
    Column(size, horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally) {
        val place = ui.focusFor(section, app).fillMaxWidth(if (!wide && inSlot) 0.72f else 1f).aspectRatio(if (wide) 16f / 9f else 1f)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) ui.onFocusApp(app) }
            // The remote's Menu button opens the app's menu too, as on most TV home screens.
            .onKeyEvent { e -> if (e.key == Key.Menu && e.type == KeyEventType.KeyUp) { ui.onMenu(app); true } else e.key == Key.Menu }
            // OK held: the menu. Watched, never consumed, so the tile's own click handling stays in step.
            .onPreviewKeyEvent { e -> held.track(e, scope) { ui.onMenu(app) }; false }
            .lift(ui, shape, focused)
        val open = { if (!held.consume()) launch(ctx, app) }
        if (banner) FastTile(app, ui, big, focused, place, moving = ui.moving == app.pkg, onClick = open)
        else Surface(
            onClick = open,
            modifier = place,
            shape = ClickableSurfaceDefaults.shape(shape), scale = scale, glow = glow, border = border,
            // Opaque: a 90% tile under a banner was one more blended layer for nothing.
            colors = ClickableSurfaceDefaults.colors(containerColor = if (banner) TILE_SOLID else Color.Transparent, focusedContainerColor = if (banner) TILE_FOCUSED else Color.Transparent)
        ) {
            IconTile(app, ui)
            LiftLight(ui, focused)
            if (Lock.isLocked(ui.cfg, app.pkg)) LockBadge(Modifier.align(if (ui.shape == "round") Alignment.BottomCenter else Alignment.TopEnd))
        }
        if (ui.cfg.showNames) {
            Text(app.label, color = TEXT, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (wide) TextAlign.Start else TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp, start = 2.dp).graphicsLayer { alpha = nameAlpha })
        }
    }
}

/**
 * A banner-style tile drawn straight onto the screen. Its rounded corners come from the shapes it draws
 * (the banner through a texture shader in a rounded rectangle), not from clipping what is inside it.
 * The TV Surface clipped every tile to an anti-aliased rounded outline; on a Mali-450 that clip, worked
 * out for every pixel of every tile, cost as much as all the rest of a frame.
 */
@Composable
private fun FastTile(app: TvApp, ui: Ui, big: Boolean, focused: Boolean, place: Modifier, moving: Boolean = false, onClick: () -> Unit) {
    val focus = ui.cfg.focus
    // Lift zooms with Modifier.lift; glow and outline zoom the tile here; none stays put.
    val zoomTo = if (focus == "glow" || focus == "outline") 1.08f else 1f
    val zoom by animateFloatAsState(if (focused) zoomTo else 1f, if (ui.motion) tween(150) else androidx.compose.animation.core.snap(), label = "zoom")
    val density = androidx.compose.ui.platform.LocalDensity.current
    val r = with(density) { (if (big) 12.dp else 10.dp).toPx() }
    val corner = androidx.compose.ui.geometry.CornerRadius(r, r)
    val dim = focus == "lift" && !focused
    val art = remember(app.art) { if (app.banner) BannerPaint(app.art) else null }
    val needFill = if (app.banner) !app.opaque else app.tint == null
    val glow = remember(ui.accent) { GlowPaint(ui.accent, with(density) { 16.dp.toPx() }) }
    val ring: Pair<Float, Color>? = if (moving) with(density) { 4.dp.toPx() } to ui.accent else when (focus) {
        "outline" -> with(density) { 3.dp.toPx() } to ui.accent
        "glow" -> with(density) { 2.dp.toPx() } to TEXT
        "lift" -> with(density) { 1.dp.toPx() } to Color.White.copy(alpha = 0.28f)
        else -> null
    }
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        place
            .then(if (zoomTo != 1f) Modifier.zIndex(if (focused) 1f else 0f).graphicsLayer { scaleX = zoom; scaleY = zoom } else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .drawWithContent {
                if (focused && focus == "glow") glow.draw(this, r)
                // Under an opaque banner or a coloured tile the fill would never show: skip it.
                if (needFill) drawRoundRect(if (focused) TILE_FOCUSED else TILE_SOLID, cornerRadius = corner)
                art?.draw(this, r, dim)
                drawContent()
                if (focused && ring != null) {
                    val w = ring.first
                    drawRoundRect(ring.second, topLeft = Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r - w / 2, r - w / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                }
            }
    ) {
        if (!app.banner) GeneratedTile(app, big, named = !ui.cfg.showNames, dim = dim, corner = r)
        LiftLight(ui, focused, corner = corner)
        if (Lock.isLocked(ui.cfg, app.pkg)) LockBadge(Modifier.align(Alignment.TopEnd))
    }
}

/** A banner cropped into a rounded rectangle by a shader: no clip, so the GPU does no per-pixel corner maths. */
private class BannerPaint(image: ImageBitmap) {
    private val bmp = image.asAndroidBitmap()
    private val shader = android.graphics.BitmapShader(bmp, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    private val matrix = android.graphics.Matrix()
    // Lift's dim: black at 12% over the banner's own pixels, in the same draw.
    private val dimFilter = android.graphics.PorterDuffColorFilter(0x1F000000, android.graphics.PorterDuff.Mode.SRC_ATOP)

    fun draw(scope: androidx.compose.ui.graphics.drawscope.DrawScope, r: Float, dim: Boolean) {
        val w = scope.size.width; val h = scope.size.height
        if (bmp.width <= 0 || bmp.height <= 0 || w <= 0f || h <= 0f) return
        // ContentScale.Crop, centred.
        val s = maxOf(w / bmp.width, h / bmp.height)
        matrix.setScale(s, s)
        matrix.postTranslate((w - bmp.width * s) / 2f, (h - bmp.height * s) / 2f)
        shader.setLocalMatrix(matrix)
        paint.shader = shader
        paint.colorFilter = if (dim) dimFilter else null
        scope.drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, w, h, r, r, paint) }
    }
}

/** A small bitmap with a gradient from the top-left corner to the bottom-right, to stretch over a 16:9 tile. */
private fun diagonal(from: Color, to: Color): ImageBitmap {
    val bmp = android.graphics.Bitmap.createBitmap(16, 9, android.graphics.Bitmap.Config.ARGB_8888)
    val p = android.graphics.Paint(android.graphics.Paint.DITHER_FLAG)
    p.shader = android.graphics.LinearGradient(0f, 0f, 16f, 9f, from.toArgb(), to.toArgb(), android.graphics.Shader.TileMode.CLAMP)
    android.graphics.Canvas(bmp).drawRect(0f, 0f, 16f, 9f, p)
    return bmp.asImageBitmap()
}

/** The glow focus style: the rounded tile's outline blurred in the accent, behind the tile. */
private class GlowPaint(accent: Color, radius: Float) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = TILE_FOCUSED.toArgb()
        setShadowLayer(radius, 0f, 0f, accent.toArgb())
    }
    fun draw(scope: androidx.compose.ui.graphics.drawscope.DrawScope, r: Float) =
        scope.drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, scope.size.width, scope.size.height, r, r, paint) }
}

/**
 * OK held on a tile. The menu opens after 600 ms, or as soon as Android marks the press as long (remotes that
 * repeat the key). The click that ends the hold is not a click: [consume] says so once.
 */
private class LongPress {
    private var job: kotlinx.coroutines.Job? = null
    private var fired = false

    fun track(e: androidx.compose.ui.input.key.KeyEvent, scope: kotlinx.coroutines.CoroutineScope, onLong: () -> Unit) {
        if (!isEnter(e)) return
        val n = e.nativeKeyEvent
        when {
            e.type == KeyEventType.KeyDown && n.repeatCount == 0 -> {
                fired = false
                job?.cancel()
                job = scope.launch { delay(600); fire(onLong) }
            }
            e.type == KeyEventType.KeyDown && n.isLongPress -> fire(onLong)
            e.type == KeyEventType.KeyUp -> job?.cancel()
        }
    }

    private fun fire(onLong: () -> Unit) {
        if (fired) return
        fired = true
        job?.cancel()
        onLong()
    }

    fun consume(): Boolean = fired.also { fired = false }
}

private fun isEnter(e: androidx.compose.ui.input.key.KeyEvent) = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter

/**
 * One step of move mode: the app moves one place left or right, or a row up or down (the dock is the first
 * row, the grid's rows follow). The new order is saved at once, in the same "order" CleanMyTV writes.
 */
private fun moveApp(ctx: android.content.Context, home: Home, pkg: String, key: Key) {
    val list = (home.dock + home.grid).map { it.pkg }.toMutableList()
    val i = list.indexOf(pkg)
    if (i < 0) return
    val dockN = home.dock.size
    val cols = home.cfg.columns.coerceAtLeast(1)
    fun rowCol(k: Int) = if (k < dockN) 0 to k else (1 + (k - dockN) / cols) to ((k - dockN) % cols)
    fun at(r: Int, c: Int) = (if (r == 0) c.coerceAtMost(dockN - 1) else dockN + (r - 1) * cols + c).coerceIn(0, list.size - 1)
    val (r, c) = rowCol(i)
    val lastRow = rowCol(list.size - 1).first
    val j = when (key) {
        Key.DirectionLeft -> i - 1
        Key.DirectionRight -> i + 1
        Key.DirectionUp -> if (r == 0) i else at(r - 1, c)
        else -> if (r == lastRow) i else at(r + 1, c)
    }.coerceIn(0, list.size - 1)
    if (j == i) return
    list.removeAt(i)
    list.add(j, pkg)
    val rest = home.cfg.order.filter { it !in list }
    ConfigStore.update(ctx, org.json.JSONObject().put("order", org.json.JSONArray(list + rest)))
}

/** What the buttons do while an app is being moved. */
@Composable
private fun MoveHint(accent: Color, modifier: Modifier) {
    Box(modifier.padding(bottom = SAFE_Y).background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 10.dp)) {
        Text(L("◀ ▶ ▲ ▼ move   OK done", "◀ ▶ ▲ ▼ — переместить   OK — готово"), color = TEXT, fontSize = 16.sp)
    }
}

/** Opens an app, through the PIN pad when it's locked. */
private fun launch(ctx: android.content.Context, app: TvApp) {
    val i = if (Lock.needsPin(ctx, app.pkg)) LockActivity.intent(ctx, app.pkg, app.launch) else app.launch
    runCatching { ctx.startActivity(i) }.onSuccess { Recent.add(ctx, app.pkg) }.onFailure { Log.w(TAG, "launch ${app.pkg}: $it") }
}

/** Rounded rectangle, rounded square, squircle (a superellipse, like Samsung's and Belle UI's) or circle. */
private fun tileShape(kind: String, big: Boolean): Shape = when (kind) {
    "square" -> RoundedCornerShape(22)
    "squircle" -> SQUIRCLE
    "round" -> CircleShape
    else -> RoundedCornerShape(if (big) 12.dp else 10.dp)
}

private val SQUIRCLE = GenericShape { size, _ ->
    val cx = size.width / 2; val cy = size.height / 2
    for (i in 0..96) {
        val t = i / 96.0 * Math.PI * 2
        val c = kotlin.math.cos(t); val s = kotlin.math.sin(t)
        val x = cx + cx * Math.signum(c) * kotlin.math.sqrt(kotlin.math.abs(c))
        val y = cy + cy * Math.signum(s) * kotlin.math.sqrt(kotlin.math.abs(s))
        if (i == 0) moveTo(x.toFloat(), y.toFloat()) else lineTo(x.toFloat(), y.toFloat())
    }
    close()
}

/** The small lock in a locked app's corner. */
@Composable
private fun LockBadge(modifier: Modifier) {
    Box(modifier.padding(6.dp).size(20.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
        Image(Icons.Outlined.Lock, "Locked", Modifier.size(12.dp), colorFilter = ColorFilter.tint(TEXT))
    }
}

/**
 * An app in one of the icon styles: its logo on a tile, every app drawn the same way.
 * Mono: the logo in one colour from the accent, on glass. Colour: white on the brand's own colour (or
 * the logo's own colours on a dark tile). Duotone: two shades of the accent on the theme's colours.
 * An app with no usable logo gets its first letter, in the same style.
 */
@Composable
private fun IconTile(app: TvApp, ui: Ui) {
    val accent = ui.accent
    val ground = Color(ui.cfg.background)
    // A picture icon has no logo to recolour: Mono and Duotone use the letter instead.
    val g = app.glyph?.takeIf { !it.picture || ui.cfg.iconStyle == "colour" }
    val ink = lerp(accent, Color.White, 0.35f)
    val back: Brush; val filter: ColorFilter?; val letterInk: Color
    when (ui.cfg.iconStyle) {
        "mono" -> { back = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.07f))); filter = ColorFilter.tint(ink); letterInk = ink }
        "duo" -> {
            back = Brush.linearGradient(listOf(lerp(ground, accent, 0.3f), lerp(ground, Color.Black, 0.2f)))
            filter = ColorFilter.colorMatrix(IconArt.duotone(lerp(accent, Color.Black, 0.25f), lerp(accent, Color.White, 0.55f))); letterInk = accent
        }
        else -> {
            val plate = g?.plate?.let { Color(it) } ?: if (g == null) lerp(accent, Color.Black, 0.35f) else null
            back = if (plate != null) Brush.linearGradient(listOf(lerp(plate, Color.White, 0.08f), lerp(plate, Color.Black, 0.25f)))
                   else Brush.linearGradient(listOf(lerp(ground, Color.White, 0.12f), lerp(ground, Color.White, 0.06f)))
            filter = if (plate != null) ColorFilter.tint(Color.White) else null; letterInk = Color.White
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(back), contentAlignment = Alignment.Center) {
        val wide = ui.shape == "wide"
        if (g != null && g.picture && ui.cfg.iconStyle == "colour") {
            Image(g.art, app.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else if (g != null && !g.picture) {
            Image(g.art, app.label, Modifier.size(width = maxWidth * 0.62f, height = maxHeight * (if (wide) 0.48f else 0.46f)), contentScale = ContentScale.Fit, colorFilter = filter)
        } else {
            Text(app.label.take(1).uppercase(), color = letterInk, fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { (minOf(maxWidth, maxHeight) * 0.42f).toSp() }, fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * A tile for an app with no TV banner, like most sideloaded apps (#4): the icon on a gradient of its own
 * colour. With names off it reads like a banner, icon on the left and the name beside it.
 */
@Composable
private fun GeneratedTile(app: TvApp, big: Boolean, named: Boolean, dim: Boolean = false, corner: Float = 0f) {
    // The icon's colour as a diagonal gradient: a 16x9 bitmap stretched over the tile, which the GPU only
    // samples, instead of a gradient shader it would work out for every pixel.
    val plate = remember(app.tint) { app.tint?.let { Color(it) }?.let { BannerPaint(diagonal(lerp(it, Color.White, 0.12f), lerp(it, Color.Black, 0.35f))) } }
    val fill = if (plate == null) Modifier else Modifier.drawBehind { plate.draw(this, corner, dim) }
    val filter = if (dim) DIM else null
    val ink = if (dim) lerp(TEXT, Color.Black, 0.12f) else TEXT
    BoxWithConstraints(Modifier.fillMaxSize().then(fill), contentAlignment = Alignment.Center) {
        // Grid tiles are ~120 dp wide: a name beside the icon would break mid-word, so it goes underneath.
        val wide = maxWidth >= 170.dp
        val icon = if (wide) (if (big) 52.dp else 44.dp) else 32.dp
        when {
            !named -> Image(app.art, null, Modifier.size(icon), colorFilter = filter)
            wide -> Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(app.art, null, Modifier.size(icon), colorFilter = filter)
                Spacer(Modifier.width(12.dp))
                Text(app.label, color = ink, fontSize = if (big) 17.sp else 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
            }
            else -> Column(Modifier.padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(app.art, null, Modifier.size(icon), colorFilter = filter)
                Spacer(Modifier.height(5.dp))
                Text(app.label, color = ink, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A folder: a 2x2 peek at its apps, the name underneath. OK opens it over the home screen. */
@Composable
private fun FolderTile(folder: Pair<String, List<TvApp>>, ui: Ui, size: Modifier) {
    val shape = RoundedCornerShape(10.dp)
    val (scale, glow, border) = focusStyle(ui, shape, lifted = true)
    var focused by remember { mutableStateOf(false) }
    // The accent mixed into the background, a quarter and then two fifths, so folders read as the theme's own.
    val ground = Color(ui.cfg.background)
    Column(size) {
        Surface(
            onClick = { ui.onFolder(folder) },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).onFocusChanged { focused = it.isFocused }.lift(ui, shape, focused),
            shape = ClickableSurfaceDefaults.shape(shape), scale = scale, glow = glow, border = border,
            colors = ClickableSurfaceDefaults.colors(containerColor = lerp(ground, ui.accent, 0.25f).copy(alpha = 0.9f), focusedContainerColor = lerp(ground, ui.accent, 0.4f))
        ) {
            Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                folder.second.take(4).chunked(2).forEach { pair ->
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        pair.forEach { app ->
                            Image(app.art, null, Modifier.weight(1f).fillMaxHeight().background(app.tint?.let { Color(it) } ?: Color.Black.copy(alpha = 0.25f), RoundedCornerShape(5.dp)), contentScale = if (app.banner) ContentScale.Crop else ContentScale.Fit)
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            LiftLight(ui, focused)
        }
        Text("${folder.first} · ${folder.second.size}", color = TEXT, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp, start = 2.dp))
    }
}

/** What another app is playing, with play/pause and next. Only there while a session has something loaded. */
@Composable
private fun NowPlayingCard(t: Track, ui: Ui) {
    Row(
        Modifier.padding(horizontal = BLEED, vertical = 12.dp).width(520.dp).background(PANEL.copy(alpha = 0.88f), RoundedCornerShape(14.dp)).padding(12.dp).focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(64.dp).background(TILE, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            if (t.art != null) Image(t.art, null, Modifier.fillMaxSize().background(Color.Black, RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
            else Image(Icons.Outlined.MusicNote, null, Modifier.size(28.dp), colorFilter = ColorFilter.tint(MUTED))
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(t.title, color = TEXT, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(t.artist, t.app).filter { it.isNotBlank() }.joinToString(" · "), color = MUTED, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoundButton(if (t.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (t.playing) "Pause" else "Play", ui) { NowPlaying.playPause() }
            RoundButton(Icons.Outlined.SkipNext, "Next", ui) { NowPlaying.next() }
        }
    }
}

// ---- Top bar pieces -------------------------------------------------------------------------------

/** Icon, temperature, today's high and low, and the place, in one muted line. */
@Composable
private fun WeatherLine(ui: Ui, size: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier) {
    val w = ui.weather ?: return
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(weatherIcon(w), null, Modifier.size(with(androidx.compose.ui.platform.LocalDensity.current) { size.toDp() * 1.3f }), colorFilter = ColorFilter.tint(MUTED))
        Spacer(Modifier.width(6.dp))
        Text("${w.temp}°  ${w.high}° / ${w.low}°  ${ui.cfg.weatherPlace}", color = MUTED, fontSize = size, fontFamily = CLOCK, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** WMO weather codes, as Open-Meteo reports them, to a drawn icon. */
private fun weatherIcon(w: WeatherNow): ImageVector = when (w.code) {
    0 -> if (w.day) Icons.Outlined.WbSunny else Icons.Outlined.NightsStay
    1, 2 -> if (w.day) Icons.Outlined.WbCloudy else Icons.Outlined.NightsStay
    3 -> Icons.Outlined.Cloud
    45, 48 -> Icons.Outlined.Dehaze
    in 71..77, 85, 86 -> Icons.Outlined.AcUnit
    in 95..99 -> Icons.Outlined.Thunderstorm
    in 51..67, in 80..82 -> Icons.Outlined.WaterDrop
    else -> Icons.Outlined.Cloud
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, ui: Ui, onClick: () -> Unit) {
    val (scale, glow, border) = focusStyle(ui, RoundedCornerShape(50), zoom = 1.12f)
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = Modifier.size(44.dp).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(CircleShape), scale = scale, glow = glow, border = border,
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.White.copy(alpha = 0.08f), focusedContainerColor = ui.accent.copy(alpha = 0.9f))
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Image(icon, label, Modifier.size(24.dp), colorFilter = ColorFilter.tint(if (focused) onAccent(ui.accent) else TEXT))
        }
    }
}

@Composable
private fun QuickButton(a: QuickAction, ui: Ui, onQuick: (QuickAction) -> Unit) {
    val (scale, glow, border) = focusStyle(ui, RoundedCornerShape(50), zoom = 1.12f)
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = { onQuick(a) },
        modifier = Modifier.size(40.dp).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(CircleShape), scale = scale, glow = glow, border = border,
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.White.copy(alpha = 0.08f), focusedContainerColor = ui.accent.copy(alpha = 0.9f))
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            QuickGlyph(a, ui, focused, 22.dp)
        }
    }
}

/**
 * The icon inside a quick button: the drawn glyph, or an app's own icon at the glyph's size plus the room
 * a glyph leaves inside its box, so app icons sit on the same centre line and look the same size.
 */
@Composable
private fun QuickGlyph(a: QuickAction, ui: Ui, focused: Boolean, size: Dp) {
    val art = a.art
    if (art != null) Image(art, a.label, Modifier.size(size + 4.dp).clip(CircleShape))
    else Image(iconFor(a, ui.cfg), a.label, Modifier.size(size), colorFilter = ColorFilter.tint(if (focused) onAccent(ui.accent) else TEXT))
}

@Composable
private fun QuickRow(a: QuickAction, ui: Ui, onQuick: (QuickAction) -> Unit, expanded: Boolean) =
    RailItem(iconFor(a, ui.cfg), a.label, ui, expanded, glyph = { focused -> QuickGlyph(a, ui, focused, 22.dp) }) { onQuick(a) }

@Composable
private fun RailItem(icon: ImageVector, label: String, ui: Ui, expanded: Boolean, glyph: (@Composable (Boolean) -> Unit)? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val (_, glow, border) = focusStyle(ui, shape)
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) onAccent(ui.accent) else TEXT
    Surface(
        onClick = onClick,
        modifier = Modifier.height(44.dp).then(if (expanded) Modifier.fillMaxWidth() else Modifier.width(44.dp)).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape), scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f), glow = glow, border = border,
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = ui.accent.copy(alpha = 0.9f))
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            // A fixed 22 dp slot, so labels line up whether the icon is a glyph or an app's.
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                if (glyph != null) glyph(focused) else Image(icon, label, Modifier.size(22.dp), colorFilter = ColorFilter.tint(ink))
            }
            if (expanded) {
                Spacer(Modifier.width(14.dp))
                Text(label, color = ink, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Greeting(cfg: HomeConfig, size: androidx.compose.ui.unit.TextUnit) {
    if (cfg.greeting.isBlank()) return
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val part = when (hour) { in 5..11 -> L("Good morning", "Доброе утро"); in 12..17 -> L("Good afternoon", "Добрый день"); in 18..23 -> L("Good evening", "Добрый вечер"); else -> L("Good evening", "Доброй ночи") }
    // The name in a light shade of the accent, light enough to read on any wallpaper.
    val name = lerp(Color(cfg.accent), Color.White, 0.45f)
    Text(buildAnnotatedString { append("$part, "); withStyle(SpanStyle(color = name)) { append(cfg.greeting) } }, color = TEXT, fontSize = size, fontWeight = FontWeight.Medium, maxLines = 2)
}

@Composable
private fun Clock(cfg: HomeConfig, timeSize: androidx.compose.ui.unit.TextUnit, dateSize: androidx.compose.ui.unit.TextUnit, align: Alignment.Horizontal) {
    if (cfg.clock == "off") return
    val ctx = LocalContext.current
    var now by remember { mutableStateOf(Date()) }
    // The text changes on the system's minute tick, and at once when the time or zone is set (the network
    // clock after a boot). Ticking every second redrew it for nothing.
    DisposableEffect(ctx) {
        val tick = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: android.content.Intent) { now = Date() }
        }
        ctx.registerReceiver(tick, android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_TIME_TICK)
            addAction(android.content.Intent.ACTION_TIME_CHANGED)
            addAction(android.content.Intent.ACTION_TIMEZONE_CHANGED)
        })
        now = Date()
        onDispose { runCatching { ctx.unregisterReceiver(tick) } }
    }
    // Its own layer: the minute turning redraws the clock, not the screen around it.
    Column(Modifier.graphicsLayer(), horizontalAlignment = align) {
        Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(now), color = TEXT, fontSize = timeSize, fontFamily = CLOCK, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false)
        if (cfg.clock == "time_date") Text(DateFormat.getDateInstance(DateFormat.FULL).format(now), color = MUTED, fontSize = dateSize, fontFamily = CLOCK)
    }
}

/** The idle screen's only text: a large clock and the weather in the lower left, inside the safe area. */
@Composable
private fun IdleClock(ui: Ui, modifier: Modifier) {
    Column(modifier.padding(start = SAFE_X, bottom = SAFE_Y + 12.dp)) {
        Clock(ui.cfg, 64.sp, 18.sp, Alignment.Start)
        WeatherLine(ui, 16.sp, Modifier.padding(top = 8.dp))
    }
}

// ---- Overlays -------------------------------------------------------------------------------------

/** A folder's apps over a dimmed home screen. Back closes it. */
@Composable
private fun FolderOverlay(name: String, list: List<TvApp>, ui: Ui, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(scrim(0.9f)), contentAlignment = Alignment.Center) {
            Column(Modifier.background(PANEL, RoundedCornerShape(16.dp)).padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text(name, color = TEXT, fontSize = 24.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = BLEED, bottom = 6.dp))
                val inner = Ui(ui.cfg, ui.accent, focus, list.firstOrNull()?.let { "folder:${it.pkg}" }, ui.onFolder, motion = ui.motion, onMenu = ui.onMenu)
                list.chunked(5).forEach { row ->
                    Row(Modifier.padding(horizontal = BLEED, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                        for (app in row) Tile("folder", app, inner, Modifier.width(148.dp), big = false)
                    }
                }
            }
        }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    }
}

/**
 * OK held on an app: open it, its page in the TV's settings, or uninstall it. Uninstall hands over to
 * Android's own dialog, which asks to confirm; a locked app asks for the PIN first. System apps can't be
 * uninstalled, so they only get the settings page, where they can be switched off.
 */
@Composable
private fun AppMenu(app: TvApp, ui: Ui, onMove: (() -> Unit)?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val focus = remember { FocusRequester() }
    val removable = remember(app.pkg) {
        runCatching { ctx.packageManager.getApplicationInfo(app.pkg, 0).flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0 }.getOrDefault(false)
    }
    var askPin by remember { mutableStateOf(false) }
    fun start(i: android.content.Intent) {
        runCatching { ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Log.w(TAG, "${app.pkg}: $it") }
    }
    val uninstall = { onClose(); start(android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.fromParts("package", app.pkg, null))) }
    val items = buildList<Pair<String, () -> Unit>> {
        add(androidx.compose.ui.res.stringResource(R.string.app_menu_open) to { onClose(); launch(ctx, app) })
        // Only apps in the dock and the grid move here; rows and folders are arranged in CleanMyTV.
        if (onMove != null) add(L("Move", "Переместить") to { onClose(); onMove() })
        add(androidx.compose.ui.res.stringResource(R.string.app_menu_info) to {
            onClose()
            // Boxes often carry both the phone and the TV settings app: go straight to the TV one, no chooser.
            val info = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", app.pkg, null))
            val tv = android.content.Intent(info).setPackage("com.android.tv.settings")
            start(if (tv.resolveActivity(ctx.packageManager) != null) tv else info)
        })
        // Hidden apps stay installed; Quick settings → Hidden apps brings them back.
        add(L("Hide from Home", "Скрыть с главного экрана") to { onClose(); hideApp(ctx, app.pkg) })
        if (removable) add(androidx.compose.ui.res.stringResource(R.string.app_menu_uninstall) to { if (Lock.needsPin(ctx, app.pkg)) askPin = true else uninstall() })
    }
    // The OK button that opened the menu is often still held: its repeats and its release belong to the
    // tile, not to "Open". The menu listens to OK only after a fresh press.
    val freshPress = remember { booleanArrayOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(scrim(0.9f)).onPreviewKeyEvent { e ->
                if (!isEnter(e) || freshPress[0]) false
                else if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { freshPress[0] = true; false }
                else true
            },
            contentAlignment = Alignment.Center
        ) {
            Column(Modifier.width(420.dp).background(PANEL, RoundedCornerShape(16.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(app.art, null, Modifier.height(40.dp).aspectRatio(if (app.banner) 16f / 9f else 1f).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(14.dp))
                    Text(app.label, color = TEXT, fontSize = 22.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                items.forEachIndexed { i, (label, action) ->
                    val shape = RoundedCornerShape(12.dp)
                    val (scale, glow, border) = focusStyle(ui, shape, zoom = 1.03f)
                    Surface(
                        onClick = action,
                        modifier = (if (i == 0) Modifier.focusRequester(focus) else Modifier).fillMaxWidth().height(52.dp),
                        shape = ClickableSurfaceDefaults.shape(shape), scale = scale, glow = glow, border = border,
                        colors = ClickableSurfaceDefaults.colors(containerColor = TILE, focusedContainerColor = TILE_FOCUSED)
                    ) {
                        Box(Modifier.fillMaxSize().padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
                            Text(label, color = TEXT, fontSize = 17.sp)
                        }
                    }
                }
            }
        }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    }
    if (askPin) Dialog(onDismissRequest = { askPin = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PinPad(androidx.compose.ui.res.stringResource(R.string.app_menu_pin), app.pkg, ui.accent) { askPin = false; uninstall() }
    }
}

@Composable
private fun InputsOverlay(inputs: List<Pair<String, String>>, ui: Ui, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(scrim(0.9f)), contentAlignment = Alignment.Center) {
            Column(Modifier.width(400.dp).background(PANEL, RoundedCornerShape(16.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L("Inputs", "Входы"), color = TEXT, fontSize = 24.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 6.dp))
                inputs.forEachIndexed { i, (id, label) ->
                    val shape = RoundedCornerShape(12.dp)
                    val (scale, glow, border) = focusStyle(ui, shape, zoom = 1.03f)
                    Surface(
                        onClick = { onClose(); openInput(ctx, id) },
                        modifier = (if (i == 0) Modifier.focusRequester(focus) else Modifier).fillMaxWidth().height(52.dp),
                        shape = ClickableSurfaceDefaults.shape(shape), scale = scale, glow = glow, border = border,
                        colors = ClickableSurfaceDefaults.colors(containerColor = TILE, focusedContainerColor = TILE_FOCUSED)
                    ) {
                        Box(Modifier.fillMaxSize().padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
                            Text(label, color = TEXT, fontSize = 17.sp)
                        }
                    }
                }
            }
        }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    }
}
