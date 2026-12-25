package com.bibliotecayt.data

/*
 * Barra lateral de desplazamiento rápido (parte pura: sin Android, se prueba en la JVM).
 * Aparece en listas largas cuando NO hay índice A–Z (orden por fecha, reproducciones, duración, etc.).
 */
const val FAST_SCROLL_MIN = 30           // por debajo de esto no hace falta

/** Posición del dedo/lista como fracción 0..1 del recorrido (0 = arriba, 1 = al final). */
fun fastScrollFraction(first: Int, total: Int, visible: Int): Float {
    val span = total - visible.coerceAtLeast(1)
    if (span <= 0) return 0f
    return (first.toFloat() / span).coerceIn(0f, 1f)
}

/** Índice al que hay que saltar para una fracción 0..1 del recorrido. */
fun fastScrollIndex(frac: Float, total: Int): Int {
    if (total <= 0) return 0
    return Math.round(frac.coerceIn(0f, 1f) * (total - 1)).coerceIn(0, total - 1)
}

/** Fracción (0..1) del recorrido para una posición del dedo dentro de la zona que recorre la manija. */
fun fastScrollDragFraction(y: Float, trackPx: Float): Float = if (trackPx <= 0f) 0f else (y / trackPx).coerceIn(0f, 1f)
