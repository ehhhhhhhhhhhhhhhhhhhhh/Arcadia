package com.bibliotecayt.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/** [modifier] va en la lista y [top] en su contentPadding. */
class KeptList(val modifier: Modifier, val top: Dp)

/**
 * Al entrar o salir de la selección múltiple cambia la cabecera y la lista se corre: se compensa desplazándola lo mismo,
 * para que la canción que mantuviste apretada quede donde estaba. Si ya estás arriba de todo, queda un margen arriba.
 */
@Composable
fun keepInPlace(state: LazyListState, selecting: Boolean): KeptList {
    var gap by remember { mutableFloatStateOf(0f) }
    val last = remember { arrayOf<Any?>(null, selecting) }        // última posición y último estado de selección
    val modifier = Modifier.onGloballyPositioned {
        val y = it.positionInRoot().y
        val old = last[0] as Float?
        val toggled = last[1] != selecting
        last[0] = y; last[1] = selecting
        if (old == null || !toggled || old == y) return@onGloballyPositioned
        val delta = y - old
        if (delta < 0f) {
            gap = -(delta - state.dispatchRawDelta(delta))          // lo que no se pudo desplazar queda como margen
        } else {
            val fromGap = minOf(gap, delta)
            gap -= fromGap
            state.dispatchRawDelta(delta - fromGap)
        }
    }
    return KeptList(modifier, with(LocalDensity.current) { gap.toDp() })
}
