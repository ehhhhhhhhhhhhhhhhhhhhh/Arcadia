package com.bibliotecayt.data

import kotlin.math.pow

/*
 * Estilo de los widgets (parte pura, se prueba en la JVM): colores de fondo permitidos, color de letras e íconos
 * que siempre contrasta con el fondo elegido, y escala del texto.
 */

data class WidgetBg(val id: String, val label: String, val argb: Int)

val WIDGET_BGS: List<WidgetBg> = listOf(
    WidgetBg("dark", "Noche", 0xFF0F0E1A.toInt()),
    WidgetBg("black", "Negro", 0xFF000000.toInt()),
    WidgetBg("arcadia", "Violeta claro", 0xFFC4C0E0.toInt()),
    WidgetBg("peach", "Coral", 0xFFFF7A52.toInt()),
    WidgetBg("light", "Claro", 0xFFF5F5F5.toInt())
)

/** Color de fondo del widget; un valor desconocido (por ejemplo de una copia vieja) vuelve al oscuro. */
fun widgetBgColor(id: String): Int = (WIDGET_BGS.firstOrNull { it.id == id } ?: WIDGET_BGS[0]).argb

private fun lin(c: Int): Double {
    val v = c / 255.0
    return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
}

/** Luminosidad relativa (WCAG) de un color ARGB, de 0 (negro) a 1 (blanco). */
fun luminance(argb: Int): Double =
    0.2126 * lin((argb shr 16) and 0xFF) + 0.7152 * lin((argb shr 8) and 0xFF) + 0.0722 * lin(argb and 0xFF)

/** Relación de contraste WCAG entre dos colores (1 a 21). */
fun contrastRatio(a: Int, b: Int): Double {
    val la = luminance(a); val lb = luminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

/** Color para letras e íconos sobre [bg]: oscuro o blanco, el que más contraste da. */
fun widgetContentColor(bg: Int): Int {
    val dark = 0xFF14121F.toInt(); val white = 0xFFFFFFFF.toInt()
    return if (contrastRatio(bg, dark) >= contrastRatio(bg, white)) dark else white
}

/** Multiplicador del tamaño de texto: "small", "normal" o "large". */
fun widgetTextScale(id: String): Float = when (id) { "small" -> 0.85f; "large" -> 1.2f; else -> 1f }

/** Opacidad 0..100 % → alfa 0..255. */
fun widgetAlphaValue(percent: Int): Int = percent.coerceIn(0, 100) * 255 / 100
