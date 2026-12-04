package io.github.wingedpanther.cleanmytv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/** A change to the TV output that the panel runs off the main thread, then reads the state again. */
internal typealias DisplayChange = (() -> Unit) -> Unit

/**
 * The Screen part of Quick settings. Size and the colour sliders apply as they change. Resolution and colour
 * format can leave the TV without a picture, so left and right only pick one, OK applies it, and it goes back
 * by itself unless it's kept within 15 seconds.
 */
internal fun LazyListScope.displayRows(s: DisplayTuning.State, accent: Color, change: DisplayChange,
                                       risky: (apply: () -> Unit, revert: () -> Unit) -> Unit) {
    item("disp-title") { PanelTitle(L("Screen", "Экран")) }

    item("disp-res") {
        // -1: the TV shows a mode this list doesn't have (an interlaced one, say); the first step leaves it.
        val now = s.modes.indexOfFirst { it.prop == s.resolution }
        var pick by remember(s.resolution) { mutableIntStateOf(now) }
        val label = if (pick == now) current(s) else s.modes.getOrNull(pick)?.let { "${it.label} ${L("Hz", "Гц")}" } ?: current(s)
        val pending = pick != now && pick >= 0
        PanelRow(L("Resolution", "Разрешение"), label, if (pending) L("OK to try it", "OK — включить") else L("Only modes this TV reports", "Только режимы, которые сообщил ТВ"), accent,
            stepper { d -> if (s.modes.isNotEmpty()) pick = (pick + d).coerceIn(0, s.modes.size - 1) }, arrows = true) {
            if (!pending) return@PanelRow
            val target = s.modes.getOrNull(pick) ?: return@PanelRow
            val old = s.resolution
            risky({ DisplayTuning.setResolution(target.prop) }, { DisplayTuning.setResolution(old) })
        }
    }
    item("disp-colour") {
        val values = DisplayTuning.COLOURS
        val now = values.indexOfFirst { it.first.equals(s.colour, ignoreCase = true) }.coerceAtLeast(0)
        var pick by remember(s.colour) { mutableIntStateOf(now) }
        PanelRow(L("Colour format", "Цветовой формат"), values[pick].second, if (pick != now) L("OK to try it", "OK — включить") else L("If colours look wrong, try RGB", "Если цвета странные — попробуйте RGB"), accent,
            stepper { d -> pick = (pick + d).coerceIn(0, values.size - 1) }, arrows = true) {
            if (pick == now) return@PanelRow
            val old = s.colour
            val target = values[pick].first
            risky({ DisplayTuning.setColour(target) }, { DisplayTuning.setColour(old) })
        }
    }
    item("disp-width") {
        PanelRow(L("Picture width", "Ширина картинки"), "${s.width} %", L("Less if the TV cuts the edges", "Меньше — если ТВ обрезает края"), accent,
            stepper { d -> val w = (s.width + d).coerceIn(80, 100); if (w != s.width) change { DisplayTuning.setSize(w, s.height) } }, arrows = true) {}
    }
    item("disp-height") {
        PanelRow(L("Picture height", "Высота картинки"), "${s.height} %", null, accent,
            stepper { d -> val h = (s.height + d).coerceIn(80, 100); if (h != s.height) change { DisplayTuning.setSize(s.width, h) } }, arrows = true) {}
    }
    for ((key, label, value) in listOf(
        Triple("brightness", L("Brightness", "Яркость"), s.brightness),
        Triple("contrast", L("Contrast", "Контраст"), s.contrast),
        Triple("saturation", L("Saturation", "Насыщенность"), s.saturation),
        Triple("hue", L("Hue", "Оттенок"), s.hue),
    )) {
        item("disp-$key") {
            PanelRow(label, value.toString(), null, accent,
                stepper { d -> val v = (value + d * 5).coerceIn(0, 100); if (v != value) change { DisplayTuning.setLevel(key, v) } }, arrows = true) {}
        }
    }
    item("disp-reset") {
        val changed = s.brightness != 50 || s.contrast != 50 || s.saturation != 50 || s.hue != 50
        PanelRow(L("Reset colours", "Сбросить цвета"), if (changed) L("OK", "OK") else L("Default", "По умолчанию"), null, accent) {
            if (changed) change { DisplayTuning.resetColour() }
        }
    }
}

/** What the TV shows now, when the list doesn't have it (an interlaced mode, say): "1920x1080i". */
private fun current(s: DisplayTuning.State): String =
    s.mode?.let { "${it.label} ${L("Hz", "Гц")}" } ?: s.resolution.substringBefore('@').ifBlank { "—" } + if (s.resolution.endsWith("-15")) "i" else ""

/** Left and right step a value; everything else goes on as usual. */
private fun stepper(step: (Int) -> Unit) = Modifier.onPreviewKeyEvent { e ->
    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    when (e.key) {
        Key.DirectionLeft -> { step(-1); true }
        Key.DirectionRight -> { step(1); true }
        else -> false
    }
}

/** After a new resolution or colour format: keep it, or it goes back by itself in 15 seconds. */
@Composable
internal fun DisplayConfirm(accent: Color, onKeep: () -> Unit, onRevert: () -> Unit) {
    var left by remember { mutableIntStateOf(15) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        while (left > 0) { delay(1000); left-- }
        onRevert()
    }
    Dialog(onDismissRequest = onRevert, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
            Column(Modifier.width(560.dp).background(Color(0xFF2D3A2E), RoundedCornerShape(16.dp)).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L("Keep this setting?", "Оставить эту настройку?"), color = Color(0xFFF0EBE5), fontSize = 22.sp, fontWeight = FontWeight.Medium)
                Text(L("The old one comes back by itself in $left s if you do nothing.", "Если ничего не нажимать, через $left с вернётся прежняя."),
                    color = Color(0xFFD7CFC4), fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.width(250.dp)) { PanelRow(L("Keep", "Оставить"), "", null, accent, Modifier.focusRequester(focus)) { onKeep() } }
                    Box(Modifier.width(250.dp)) { PanelRow(L("Go back", "Вернуть"), "", null, accent) { onRevert() } }
                }
            }
        }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    }
}
