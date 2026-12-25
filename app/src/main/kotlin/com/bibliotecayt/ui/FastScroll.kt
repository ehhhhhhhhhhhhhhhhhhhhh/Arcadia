package com.bibliotecayt.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Barra de desplazamiento rápido: una manija a la derecha que aparece al desplazar listas largas y se puede arrastrar
 * para recorrer toda la lista de una. Se usa cuando no hay índice A–Z (la lista no está ordenada por texto).
 * Se apaga en Ajustes → Biblioteca. Solo ocupa lugar (y recibe toques) mientras la manija está visible.
 */
class FastScroller(val first: () -> Int, val visible: () -> Int, val scrollTo: suspend (Int) -> Unit)

fun fastScroller(ls: LazyListState) = FastScroller({ ls.firstVisibleItemIndex }, { ls.layoutInfo.visibleItemsInfo.size }, { ls.scrollToItem(it) })
fun fastScroller(gs: LazyGridState) = FastScroller({ gs.firstVisibleItemIndex }, { gs.layoutInfo.visibleItemsInfo.size }, { gs.scrollToItem(it) })

@Composable
fun FastScrollBar(total: Int, scroller: FastScroller) {
    if (!App.settings.fastScroll || total < FAST_SCROLL_MIN) return
    val scope = rememberCoroutineScope()
    val totalNow by rememberUpdatedState(total)
    var heightPx by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(0f) }
    var lastIdx by remember { mutableIntStateOf(-1) }
    val first = scroller.first()
    var seen by remember { mutableIntStateOf(first) }
    var show by remember { mutableStateOf(false) }
    // aparece al desplazar (no al abrir la pantalla) y se esconde 1,2 s después de dejar de moverla
    LaunchedEffect(first) { if (first != seen) { seen = first; show = true } }
    LaunchedEffect(first, dragging, show) { if (show && !dragging) { delay(1200); show = false } }
    val a by animateFloatAsState(if (show || dragging) 1f else 0f, tween(180), label = "fastscroll")
    val thumbPx = with(androidx.compose.ui.platform.LocalDensity.current) { 52.dp.toPx() }
    val primary = MaterialTheme.colorScheme.primary

    Box(Modifier.fillMaxSize().onSizeChanged { heightPx = it.height.coerceAtLeast(1) }) {
        if (a > 0.01f) {
            val track = (heightPx - thumbPx).coerceAtLeast(1f)
            val frac = if (dragging) dragFrac else fastScrollFraction(first, total, scroller.visible())
            Box(
                Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (frac * track).toInt()) }
                    .width(26.dp).height(52.dp).alpha(a)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragging = true; dragFrac = fastScrollFraction(scroller.first(), totalNow, scroller.visible()); lastIdx = -1 },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                            onVerticalDrag = { change, dy ->
                                change.consume()
                                dragFrac = (dragFrac + dy / track).coerceIn(0f, 1f)
                                val idx = fastScrollIndex(dragFrac, totalNow)
                                if (idx != lastIdx) { lastIdx = idx; scope.launch { scroller.scrollTo(idx) } }
                            }
                        )
                    },
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(Modifier.padding(end = 3.dp).width(if (dragging) 8.dp else 5.dp).fillMaxHeight()
                    .background(primary.copy(alpha = if (dragging) 0.95f else 0.7f), RoundedCornerShape(4.dp)))
            }
        }
    }
}
