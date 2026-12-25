package com.bibliotecayt.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import com.bibliotecayt.App
import com.bibliotecayt.data.SplashLogic

/**
 * Animación de entrada (~1,4 s): las barras del logo se encienden una tras otra, quedan encendidas y el logo se acerca hasta atravesar la pantalla.
 * La app se compone DEBAJO desde el segundo cuadro, así que carga mientras esto se anima y no se agrega espera.
 * Solo en un arranque nuevo (no al girar la pantalla) y solo si las animaciones están activadas.
 */
@Composable
fun LaunchSplashHost(content: @Composable () -> Unit) {
    var played by rememberSaveable { mutableStateOf(false) }
    val play = remember { SplashLogic.shouldPlay(animMs(100), played, App.settings.splashAnim) }
    if (!play) { content(); return }

    // Primer cuadro: solo el cartel (aparece al instante, igual que la pantalla de arranque del sistema). Desde el segundo, la app.
    var contentOn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { androidx.compose.runtime.withFrameNanos { }; contentOn = true }
    if (contentOn) content()
    if (!played) LaunchSplash { played = true }
}

private val Night = Color(0xFF0F0E1A)
// (x0, x1, y0, y1) de cada barra en el lienzo de 108 del logo, y su color
private val Bars = listOf(
    floatArrayOf(23.15f, 31.6f, 41f, 67f), floatArrayOf(36.45f, 44.9f, 32.5f, 75.5f), floatArrayOf(49.75f, 58.2f, 23f, 85f),
    floatArrayOf(63.05f, 71.5f, 36.5f, 71.5f), floatArrayOf(76.35f, 84.8f, 44f, 64f)
)
private val BarColors = listOf(Color(0xFF8A86AB), Color(0xFFC4C0E0), Color(0xFFFF7A52), Color(0xFFC4C0E0), Color(0xFF8A86AB))

@Composable
private fun LaunchSplash(onDone: () -> Unit) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        t.animateTo(SplashLogic.TOTAL_MS.toFloat(), tween(SplashLogic.TOTAL_MS, easing = LinearEasing))
        onDone()
    }
    Box(
        Modifier.fillMaxSize()
            // mientras dura, los toques no pasan a la pantalla de abajo (que todavía no se ve)
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val ms = t.value
            val alpha = SplashLogic.overlayAlpha(ms)
            if (alpha <= 0f) return@Canvas
            drawRect(Night.copy(alpha = alpha))
            val unit = size.width * 0.42f / 61.65f            // el logo ocupa ~42 % del ancho
            val cx = size.width / 2f; val cy = size.height / 2f
            fun px(x: Float) = cx + (x - 54f) * unit
            fun py(y: Float) = cy + (y - 54f) * unit
            scale(SplashLogic.zoomScale(ms), pivot = Offset(cx, cy)) {
                Bars.forEachIndexed { i, b ->
                    val p = SplashLogic.pulse(i, ms)
                    val centre = i == 2
                    val x0 = px(b[0]); val x1 = px(b[1])
                    val h = (b[3] - b[2]) * unit * (1f + (if (centre) 0.2f else 0.12f) * p)
                    val mid = py((b[2] + b[3]) / 2f)
                    val w = x1 - x0
                    // halo: una barra apenas más ancha y transparente
                    if (p > 0f) drawRoundRect(BarColors[i].copy(alpha = alpha * p * (if (centre) 0.35f else 0.2f)),
                        Offset(x0 - w * 0.35f, mid - h / 2f - w * 0.2f), Size(w * 1.7f, h + w * 0.4f), CornerRadius(w))
                    val color = lerp(BarColors[i], Color.White, p * (if (centre) 0.5f else 0.4f))
                    // apagada hasta que le toca, y después queda encendida
                    drawRoundRect(color.copy(alpha = alpha * SplashLogic.presence(i, ms)), Offset(x0, mid - h / 2f), Size(w, h), CornerRadius(w / 2f))
                }
            }
        }
    }
}
