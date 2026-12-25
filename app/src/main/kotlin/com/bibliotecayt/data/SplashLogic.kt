package com.bibliotecayt.data

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/*
 * Línea de tiempo de la animación de entrada (todo en milisegundos). Puro: se prueba en la JVM.
 *    0 – 160 ms : el logo aparece con las cinco barras apagadas.
 *  160 – 940 ms : una ola recorre las barras de izquierda a derecha: cada una destella y QUEDA encendida (la central, coral, brilla más).
 *  940 – 1400 ms: el logo se acerca hasta pasar por la pantalla y se desvanece, mostrando la app que ya cargó por debajo.
 * La app se compone debajo desde el segundo cuadro y carga mientras se anima: alargarla para que se note no hace más lenta la app.
 * Se puede quitar en Ajustes → Animación de entrada.
 */
object SplashLogic {
    const val TOTAL_MS = 1400
    const val BARS = 5
    const val WAVE_START_MS = 160
    const val STEP_MS = 110
    const val PULSE_MS = 340
    const val ZOOM_START_MS = 940
    const val MAX_ZOOM = 22f
    /** Cuánto se ve una barra que todavía no se encendió (0 = invisible, 1 = como encendida). */
    const val DIM = 0.28f

    /** Brillo de la barra [i] (0..1..0) en el instante [ms]. */
    fun pulse(i: Int, ms: Float): Float {
        val x = (ms - WAVE_START_MS - i * STEP_MS) / PULSE_MS
        return if (x <= 0f || x >= 1f) 0f else sin(PI.toFloat() * x)
    }

    /** Presencia de la barra [i]: apagada (DIM) hasta que le toca, sube durante el destello y después se queda encendida (1). */
    fun presence(i: Int, ms: Float): Float {
        val x = ((ms - WAVE_START_MS - i * STEP_MS) / (PULSE_MS * 0.5f)).coerceIn(0f, 1f)
        val smooth = x * x * (3f - 2f * x)
        return DIM + (1f - DIM) * smooth
    }

    /** 0 antes del acercamiento, 1 al terminar; acelera como un «zoom» de cine. */
    fun zoomProgress(ms: Float): Float {
        val x = ((ms - ZOOM_START_MS) / (TOTAL_MS - ZOOM_START_MS)).coerceIn(0f, 1f)
        return x.pow(2.2f)
    }

    fun zoomScale(ms: Float): Float = 1f + (MAX_ZOOM - 1f) * zoomProgress(ms)

    /** Opacidad de todo el cartel de entrada: entero al principio, se disuelve en la segunda mitad del acercamiento. */
    fun overlayAlpha(ms: Float): Float {
        val x = ((ms - ZOOM_START_MS) / (TOTAL_MS - ZOOM_START_MS)).coerceIn(0f, 1f)
        return if (x <= 0.45f) 1f else (1f - (x - 0.45f) / 0.55f).coerceIn(0f, 1f)
    }

    /** ¿Se muestra la animación? No si el usuario la quitó en Ajustes, desactivó las animaciones o si la pantalla se recrea (girar, restaurar). */
    fun shouldPlay(animationsMs: Int, alreadyPlayed: Boolean, enabled: Boolean = true): Boolean = enabled && animationsMs > 0 && !alreadyPlayed
}
