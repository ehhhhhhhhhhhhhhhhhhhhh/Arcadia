package com.bibliotecayt.ui

/**
 * Paleta de Arcadia, sacada del logo de las cinco barras (valores medidos sobre el PNG original):
 * fondo noche #0F0E1A, violeta apagado #8A86AB, gris violáceo claro #C4C0E0 y rojo coral #FF7A52.
 * Son enteros ARGB simples (sin Compose) para poder probar el contraste en la JVM.
 * El gris violáceo es el color de identidad (botones, selección, indicadores); el coral es el acento cálido, el de la barra central.
 */
object ArcadiaPalette {
    const val LOGO_NIGHT = 0xFF0F0E1A.toInt()
    const val LOGO_VIOLET = 0xFF8A86AB.toInt()
    const val LOGO_LAVENDER = 0xFFC4C0E0.toInt()
    const val LOGO_CORAL = 0xFFFF7A52.toInt()

    class Scheme(
        val primary: Int, val onPrimary: Int, val primaryContainer: Int, val onPrimaryContainer: Int,
        val secondary: Int, val onSecondary: Int, val secondaryContainer: Int, val onSecondaryContainer: Int,
        val tertiary: Int, val onTertiary: Int,
        val background: Int, val surface: Int, val onSurface: Int, val surfaceVariant: Int, val onSurfaceVariant: Int,
        val outline: Int, val outlineVariant: Int,
        val containerLowest: Int, val containerLow: Int, val container: Int, val containerHigh: Int, val containerHighest: Int
    )

    val dark = Scheme(
        primary = 0xFFC4C0E0.toInt(), onPrimary = 0xFF26233F.toInt(),
        primaryContainer = 0xFF3A3660.toInt(), onPrimaryContainer = 0xFFE4E0FF.toInt(),
        secondary = 0xFFFF7A52.toInt(), onSecondary = 0xFF4A1500.toInt(),
        secondaryContainer = 0xFF5E2A18.toInt(), onSecondaryContainer = 0xFFFFDBCF.toInt(),
        tertiary = 0xFFA8A3CF.toInt(), onTertiary = 0xFF2B2850.toInt(),
        background = 0xFF0F0E1A.toInt(), surface = 0xFF0F0E1A.toInt(), onSurface = 0xFFE6E3F2.toInt(),
        surfaceVariant = 0xFF2E2B45.toInt(), onSurfaceVariant = 0xFFC9C5DD.toInt(),
        outline = 0xFF938FAF.toInt(), outlineVariant = 0xFF2E2B45.toInt(),
        containerLowest = 0xFF0A0914.toInt(), containerLow = 0xFF141322.toInt(), container = 0xFF181727.toInt(),
        containerHigh = 0xFF221F33.toInt(), containerHighest = 0xFF2D2A40.toInt()
    )

    val light = Scheme(
        primary = 0xFF5B5791.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
        primaryContainer = 0xFFE4E0FF.toInt(), onPrimaryContainer = 0xFF1B1740.toInt(),
        secondary = 0xFFB8431F.toInt(), onSecondary = 0xFFFFFFFF.toInt(),
        secondaryContainer = 0xFFFFDBCF.toInt(), onSecondaryContainer = 0xFF3A0D00.toInt(),
        tertiary = 0xFF6E6A94.toInt(), onTertiary = 0xFFFFFFFF.toInt(),
        background = 0xFFFCF8FF.toInt(), surface = 0xFFFCF8FF.toInt(), onSurface = 0xFF1B1A24.toInt(),
        surfaceVariant = 0xFFE5E1F0.toInt(), onSurfaceVariant = 0xFF47455A.toInt(),
        outline = 0xFF78768F.toInt(), outlineVariant = 0xFFC9C5DD.toInt(),
        containerLowest = 0xFFFFFFFF.toInt(), containerLow = 0xFFF6F2FF.toInt(), container = 0xFFF0ECFA.toInt(),
        containerHigh = 0xFFEAE6F4.toInt(), containerHighest = 0xFFE4E0EE.toInt()
    )

    private fun lin(c: Int): Double { val v = c / 255.0; return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4) }
    fun luminance(argb: Int): Double =
        0.2126 * lin((argb shr 16) and 255) + 0.7152 * lin((argb shr 8) and 255) + 0.0722 * lin(argb and 255)

    /** Contraste WCAG entre dos colores (1 a 21). El texto normal pide 4,5 o más. */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
}
