package com.bibliotecayt.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcadiaPaletteTest {
    private fun check(name: String, s: ArcadiaPalette.Scheme) {
        val text = listOf(
            "onPrimary" to (s.onPrimary to s.primary),
            "onPrimaryContainer" to (s.onPrimaryContainer to s.primaryContainer),
            "onSecondary" to (s.onSecondary to s.secondary),
            "onSecondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
            "onTertiary" to (s.onTertiary to s.tertiary),
            "onSurface/surface" to (s.onSurface to s.surface),
            "onSurface/containerHighest" to (s.onSurface to s.containerHighest),
            "onSurfaceVariant/surfaceVariant" to (s.onSurfaceVariant to s.surfaceVariant),
            "onSurfaceVariant/surface" to (s.onSurfaceVariant to s.surface)
        )
        for ((n, p) in text) assertTrue("$name $n = ${ArcadiaPalette.contrast(p.first, p.second)}", ArcadiaPalette.contrast(p.first, p.second) >= 4.5)
        val ui = listOf("primary" to s.primary, "secondary" to s.secondary, "tertiary" to s.tertiary)
        for ((n, c) in ui) assertTrue("$name $n sobre surface = ${ArcadiaPalette.contrast(c, s.surface)}", ArcadiaPalette.contrast(c, s.surface) >= 3.0)
        assertTrue("$name borde", ArcadiaPalette.contrast(s.outline, s.surface) >= 3.0)
    }

    @Test fun darkSchemeIsReadable() = check("oscuro", ArcadiaPalette.dark)
    @Test fun lightSchemeIsReadable() = check("claro", ArcadiaPalette.light)

    @Test fun logoColorsAreTheOnesMeasuredOnTheImage() {
        assertEquals(0xFF0F0E1A.toInt(), ArcadiaPalette.LOGO_NIGHT)
        assertEquals(0xFF8A86AB.toInt(), ArcadiaPalette.LOGO_VIOLET)
        assertEquals(0xFFC4C0E0.toInt(), ArcadiaPalette.LOGO_LAVENDER)
        assertEquals(0xFFFF7A52.toInt(), ArcadiaPalette.LOGO_CORAL)
        assertEquals(ArcadiaPalette.LOGO_LAVENDER, ArcadiaPalette.dark.primary)
        assertEquals(ArcadiaPalette.LOGO_CORAL, ArcadiaPalette.dark.secondary)
        assertEquals(ArcadiaPalette.LOGO_NIGHT, ArcadiaPalette.dark.background)
    }

    @Test fun logoReadsOnItsOwnBackground() {
        // las cinco barras tienen que distinguirse del fondo noche (mínimo 3:1 para elementos gráficos)
        for (c in listOf(ArcadiaPalette.LOGO_VIOLET, ArcadiaPalette.LOGO_LAVENDER, ArcadiaPalette.LOGO_CORAL))
            assertTrue(ArcadiaPalette.contrast(c, ArcadiaPalette.LOGO_NIGHT) >= 3.0)
    }

    @Test fun contrastKnownValues() {
        assertEquals(21.0, ArcadiaPalette.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
        assertEquals(1.0, ArcadiaPalette.contrast(0xFF123456.toInt(), 0xFF123456.toInt()), 0.0001)
    }
}
