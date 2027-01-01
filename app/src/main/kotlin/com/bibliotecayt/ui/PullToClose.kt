package com.bibliotecayt.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity

/** Cuánto se bajó el reproductor, cómo moverlo y qué hacer al soltar. */
class PullToClose(val pulled: () -> Float, val onPull: (Float) -> Unit, val onRelease: (Float) -> Unit)

/**
 * Va ANTES de verticalScroll: se arrastra desde cualquier parte (portada incluida) y el contenido sigue desplazándose normal.
 * Solo cierra si el dedo se apoyó estando ya arriba de todo; si habías bajado, primero se sube y en otro gesto se cierra.
 */
fun Modifier.pullToClose(pull: PullToClose?, scroll: ScrollState): Modifier = if (pull == null) this else composed {
    val current by rememberUpdatedState(pull)
    val atTop = remember { booleanArrayOf(true) }
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val p = current.pulled()
                if (source != NestedScrollSource.UserInput || p <= 0f || available.y >= 0f) return Offset.Zero
                val used = maxOf(available.y, -p)          // volver a subir primero devuelve el reproductor a su lugar
                current.onPull(used)
                return Offset(0f, used)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || !atTop[0] || available.y <= 0f) return Offset.Zero
                current.onPull(available.y)
                return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (current.pulled() <= 0f) return Velocity.Zero
                current.onRelease(available.y)
                return available
            }
        }
    }
    Modifier
        .pointerInput(scroll) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                atTop[0] = scroll.value == 0
            }
        }
        .nestedScroll(connection)
}
