package com.bibliotecayt.data

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/*
 * Línea de tiempo de la animación de entrada (todo en milisegundos). Puro: se prueba en la JVM.
 *  0 – 440 ms : una ola de brillo recorre las cinco barras de izquierda a derecha (la central, coral, brilla más).
 *  440 – 760 ms: el logo se acerca hasta pasar por la pantalla y se desvanece, mostrando la app que ya cargó por debajo.
 * El total (760 ms) cabe en lo que tarda la app en abrir: no suma espera, la app carga mientras se anima.
 */
object SplashLogic {
    const val TOTAL_MS = 760
    const val BARS = 5
    const val STEP_MS = 60
    const val PULSE_MS = 200
    const val ZOOM_START_MS = 440
    const val MAX_ZOOM = 22f

    /** Brillo de la barra [i] (0..1..0) en el instante [ms]. */
    fun pulse(i: Int, ms: Float): Float {
        val x = (ms - i * STEP_MS) / PULSE_MS
        return if (x <= 0f || x >= 1f) 0f else sin(PI.toFloat() * x)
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

    /** ¿Se muestra la animación? No si el usuario desactivó las animaciones o si la pantalla se recrea (girar, restaurar). */
    fun shouldPlay(animationsMs: Int, alreadyPlayed: Boolean): Boolean = animationsMs > 0 && !alreadyPlayed
}
