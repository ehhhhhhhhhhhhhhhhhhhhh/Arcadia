package com.bibliotecayt.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.RowFx
import com.bibliotecayt.data.rowFx
import com.bibliotecayt.player.PlayerController

/**
 * Efecto de "está sonando" para las filas. Solo la fila de la canción actual lee el estado del reproductor
 * (las demás no se recomponen al pausar o cambiar de tema) y solo esa fila anima.
 */
@Composable
fun nowPlayingFx(videoId: String): RowFx {
    val st = App.settings
    if (!st.nowPlayingFx || PlayerController.currentVideoId != videoId) return RowFx.NONE
    return rowFx(true, PlayerController.isPlaying, PlayerController.buffering, true, NetPolicy.reduceVisuals(), st.animScale)
}

/** Marca sobre la miniatura: barras que bailan (suena), quietas (pausa) o una ruedita (cargando). */
@Composable
fun NowPlayingMark(fx: RowFx, modifier: Modifier = Modifier) {
    if (fx == RowFx.NONE) return
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
        when (fx) {
            RowFx.LOADING -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
            RowFx.BARS -> DancingBars(MaterialTheme.colorScheme.primary)
            else -> Canvas(Modifier.size(18.dp)) { drawBars(Color.White, 0.55f, 0.95f, 0.7f) }
        }
    }
}

@Composable
private fun DancingBars(color: Color) {
    val t = rememberInfiniteTransition(label = "nowplaying")
    val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(430, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(0.35f, 0.95f, infiniteRepeatable(tween(560, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    val c by t.animateFloat(0.2f, 0.9f, infiniteRepeatable(tween(360, easing = LinearEasing), RepeatMode.Reverse), label = "c")
    // los valores se leen al dibujar: solo se redibuja el Canvas, no se recompone la fila
    Canvas(Modifier.size(18.dp)) { drawBars(color, a, b, c) }
}

private fun DrawScope.drawBars(color: Color, a: Float, b: Float, c: Float) {
    val w = size.width / 5f
    listOf(a, b, c).forEachIndexed { i, h ->
        val bh = size.height * h
        drawRoundRect(color, Offset(i * 2 * w, size.height - bh), Size(w, bh), CornerRadius(w / 2f))
    }
}
