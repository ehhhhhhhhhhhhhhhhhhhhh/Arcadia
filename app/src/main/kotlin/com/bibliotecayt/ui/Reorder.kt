package com.bibliotecayt.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Arrastrar para reordenar (las "tres rayitas" ≡ a la izquierda de cada fila) y deslizar hacia el costado para quitar.
 *
 * Cómo funciona (más robusto que la versión anterior):
 *  - La posición del dedo se calcula siempre desde donde arrancó la fila + lo que se movió el dedo; no depende
 *    de que el layout ya se haya actualizado después de un intercambio.
 *  - La fila arrastrada se dibuja con una traslación que se recalcula con su posición REAL en cada cuadro, así
 *    sigue exactamente bajo el dedo aunque la lista se acomode o se desplace.
 *  - Cerca del borde de la lista se desplaza sola.
 *  - Si la deslizás hacia un costado más allá del umbral y la soltás, se llama a [onRemove] (si existe).
 */
class Reorder(private val ls: LazyListState, private val header: Int) {
    var onMove: (Int, Int) -> Unit = { _, _ -> }
    var onDrop: (Int, Int) -> Unit = { _, _ -> }
    var onRemove: ((Int) -> Unit)? = null
    var removeThresholdPx = 240f
    private var edgePx = 90f

    var key by mutableStateOf<Any?>(null); private set
    var dragX by mutableFloatStateOf(0f); private set
    private var totalDy by mutableFloatStateOf(0f)
    private var startOffset = 0
    private var from = -1
    private var cur = -1

    fun configure(thresholdPx: Float, edge: Float) { removeThresholdPx = thresholdPx; edgePx = edge }

    fun start(index: Int, k: Any) {
        val info = ls.layoutInfo.visibleItemsInfo.firstOrNull { it.key == k } ?: return
        from = index; cur = index; key = k
        totalDy = 0f; dragX = 0f; startOffset = info.offset
    }

    /** Cuánto hay que correr la fila (en Y) para que siga bajo el dedo. Se lee al dibujar. */
    fun translationY(): Float {
        val k = key ?: return 0f
        val info = ls.layoutInfo.visibleItemsInfo.firstOrNull { it.key == k } ?: return totalDy
        return totalDy + startOffset - info.offset
    }

    /** Qué tan cerca está de quitarse (0..1), para ir desvaneciendo la fila. */
    fun removeProgress(): Float = if (onRemove == null) 0f else (abs(dragX) / removeThresholdPx).coerceIn(0f, 1f)

    private fun checkSwap() {
        val k = key ?: return
        if (abs(dragX) > removeThresholdPx * 0.35f) return        // la estás sacando hacia un costado: no reordenar
        val infos = ls.layoutInfo.visibleItemsInfo
        val me = infos.firstOrNull { it.key == k } ?: return
        val center = startOffset + totalDy + me.size / 2f
        val other = infos.firstOrNull { it.key != k && it.index >= header && center >= it.offset && center <= it.offset + it.size } ?: return
        val target = other.index - header
        if (target < 0 || target == cur) return
        // de a un lugar por vez: con el diseño todavía sin actualizar (varios eventos por cuadro) un salto grande se pasaba de largo
        val to = if (target > cur) cur + 1 else cur - 1
        onMove(cur, to); cur = to
    }

    fun drag(dx: Float, dy: Float) {
        if (key == null) return
        totalDy += dy
        dragX += dx
        checkSwap()
    }

    /** Se llama cada ~16 ms mientras se arrastra: desplaza la lista si el dedo está cerca de un borde. */
    suspend fun autoScroll() {
        val k = key ?: return
        val info = ls.layoutInfo
        val me = info.visibleItemsInfo.firstOrNull { it.key == k } ?: return
        val center = startOffset + totalDy + me.size / 2f
        val top = info.viewportStartOffset + edgePx
        val bottom = info.viewportEndOffset - edgePx
        val delta = when {
            center < top -> -((top - center) / edgePx).coerceIn(0.1f, 1f) * 28f
            center > bottom -> ((center - bottom) / edgePx).coerceIn(0.1f, 1f) * 28f
            else -> 0f
        }
        if (delta != 0f) { ls.scrollBy(delta); checkSwap() }
    }

    fun end() {
        if (key == null) return
        val remove = onRemove
        if (remove != null && abs(dragX) > removeThresholdPx) remove(cur)
        else if (from >= 0 && from != cur) onDrop(from, cur)
        key = null; dragX = 0f; totalDy = 0f; from = -1; cur = -1
    }
}

@Composable
fun rememberReorder(
    ls: LazyListState, header: Int,
    onMove: (Int, Int) -> Unit, onDrop: (Int, Int) -> Unit, onRemove: ((Int) -> Unit)? = null
): Reorder {
    val r = remember(ls, header) { Reorder(ls, header) }
    val d = LocalDensity.current
    r.configure(with(d) { 96.dp.toPx() }, with(d) { 72.dp.toPx() })
    r.onMove = onMove
    r.onDrop = onDrop
    r.onRemove = onRemove
    LaunchedEffect(r.key) {
        while (r.key != null) { r.autoScroll(); delay(16) }
    }
    return r
}

/** Modificador para el ícono ≡: al tocarlo y arrastrar mueve la fila (o la quita si la deslizás hacia un costado). */
@Composable
fun Modifier.dragHandle(r: Reorder, index: Int, key: Any): Modifier {
    val idx by rememberUpdatedState(index)
    return this.pointerInput(key) {
        detectDragGestures(
            onDragStart = { Haptics.fire("reorder", "click"); r.start(idx, key) },
            onDrag = { change, amount -> change.consume(); r.drag(amount.x, amount.y) },
            onDragEnd = { r.end() },
            onDragCancel = { r.end() }
        )
    }
}

/** La fila que se está arrastrando se dibuja encima y sigue al dedo (en Y y en X). */
fun Modifier.draggedLayer(r: Reorder, key: Any): Modifier =
    if (r.key == key) this.zIndex(1f).graphicsLayer {
        translationY = r.translationY()
        translationX = r.dragX
        alpha = 0.95f - 0.6f * r.removeProgress()
    } else this
