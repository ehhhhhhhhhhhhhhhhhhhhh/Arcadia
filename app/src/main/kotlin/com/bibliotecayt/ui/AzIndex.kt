package com.bibliotecayt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * Índice A–Z para saltar en una lista larga. Todo es opcional y se apaga desde Ajustes (Biblioteca):
 *  - azIndex:   si está apagado no se compone ni se calcula nada;
 *  - azRail:    muestra el indicador a un costado (apagado: el índice sigue funcionando arrastrando desde el borde derecho);
 *  - azLetters: muestra la letra grande mientras arrastrás;
 *  - azStyle:   "rail" (letras en columna), "wheel" (rueda: las letras se curvan y se agrandan cerca de la actual) o
 *               "bubble" (solo una manija con la letra actual, arrastrable).
 */
class AzScroller(val first: () -> Int, val scrollTo: suspend (Int) -> Unit)

fun azScroller(ls: LazyListState) = AzScroller({ ls.firstVisibleItemIndex }, { ls.scrollToItem(it) })
fun azScroller(gs: LazyGridState) = AzScroller({ gs.firstVisibleItemIndex }, { gs.scrollToItem(it) })

/** ¿Hay que mostrar el índice? (activado en Ajustes y la lista está ordenada por texto) */
fun azEnabled(sortedByText: Boolean): Boolean = App.settings.azIndex && sortedByText

/** Lugar que hay que dejarle a la derecha de la lista para que el indicador no tape los botones de las filas. */
fun azEndPadding(): Dp = if (App.settings.azIndex && App.settings.azRail && App.settings.azStyle != "bubble") 18.dp else 0.dp

@Composable
fun AzIndex(texts: List<String>, scroller: AzScroller) {
    val s = App.settings
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val starts by produceState(emptyMap<Char, Int>(), texts) { value = withContext(Dispatchers.Default) { letterStarts(texts) } }
    var dragging by remember { mutableStateOf(false) }
    var flash by remember { mutableIntStateOf(0) }
    var active by remember { mutableStateOf<Char?>(null) }
    var heightPx by remember { mutableIntStateOf(1) }
    var lastIdx by remember { mutableIntStateOf(-1) }
    val current by remember(texts) { derivedStateOf { letterOfIndex(texts, scroller.first()) } }
    val textsNow by rememberUpdatedState(texts)
    val style = s.azStyle
    val rail = azLetters(s.sortSymbols)
    val railNow by rememberUpdatedState(rail)
    val primary = MaterialTheme.colorScheme.primary
    val dim = MaterialTheme.colorScheme.onSurfaceVariant

    // el cartel de la letra desaparece un momento después de tocar
    LaunchedEffect(flash) { if (flash > 0) { delay(600); if (!dragging) active = null } }

    fun touch(y: Float) {
        val all = textsNow
        if (all.isEmpty()) return
        val frac = (y / heightPx).coerceIn(0f, 1f)
        val letter: Char
        val idx: Int?
        if (style == "bubble") {
            val i = (frac * (all.size - 1)).toInt().coerceIn(0, all.size - 1)
            idx = i
            letter = indexLetter(all[i])
        } else {
            letter = letterAt(frac, railNow)
            idx = jumpIndex(letter, starts)
        }
        if (active != letter) { active = letter; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        if (idx != null && idx != lastIdx) { lastIdx = idx; scope.launch { scroller.scrollTo(idx) } }
    }

    fun release() { dragging = false; lastIdx = -1; flash++ }

    Box(Modifier.fillMaxSize()) {
        // cartel grande con la letra
        if (s.azLetters && active != null && (dragging || flash > 0)) {
            Box(
                Modifier.align(Alignment.Center).size(84.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(active.toString(), fontSize = 44.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        // zona del índice (visible o no)
        Box(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(if (s.azRail) 22.dp else 16.dp)
                .onSizeChanged { heightPx = it.height.coerceAtLeast(1) }
                .pointerInput(texts.size, style) {
                    detectVerticalDragGestures(
                        onDragStart = { dragging = true; touch(it.y) },
                        onDragEnd = { release() },
                        onDragCancel = { release() },
                        onVerticalDrag = { change, _ -> change.consume(); touch(change.position.y) }
                    )
                }
                .pointerInput(texts.size, style) {
                    detectTapGestures(onTap = { o -> touch(o.y); flash++; lastIdx = -1 })
                }
        ) {
            if (s.azRail) when (style) {
                "bubble" -> {
                    val total = (texts.size - 1).coerceAtLeast(1)
                    val frac = (scroller.first().toFloat() / total).coerceIn(0f, 1f)
                    val thumbPx = (heightPx * 0.07f).coerceAtLeast(90f)
                    Box(
                        Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (frac * (heightPx - thumbPx)).toInt().coerceAtLeast(0)) }
                            .width(20.dp).height(34.dp).background(primary.copy(alpha = 0.85f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) { Text((current ?: '#').toString(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary) }
                }
                else -> {
                    val wheel = style == "wheel"
                    val sel = active ?: current
                    val selIdx = rail.indexOf(sel)
                    Column(Modifier.fillMaxSize().then(if (dragging) Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f), RoundedCornerShape(10.dp)) else Modifier),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        rail.forEachIndexed { i, l ->
                            val present = starts.containsKey(l)
                            val on = l == sel
                            val dx = if (wheel) -(sin(PI * i / (rail.size - 1)) * 6).toFloat() else 0f
                            val grow = if (wheel && selIdx >= 0) max(0f, 1f - abs(i - selIdx) / 3f) * 5f else 0f
                            Box(Modifier.weight(1f).fillMaxWidth().offset(x = dx.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    l.toString(), fontSize = (10f + grow).sp, lineHeight = (10f + grow).sp,
                                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                                    color = when { on -> primary; present -> dim; else -> dim.copy(alpha = 0.3f) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
