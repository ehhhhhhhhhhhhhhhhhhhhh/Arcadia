package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLogicTest {
    @Test fun unknownBackgroundFallsBackToDark() {
        assertEquals(0xFF0F0E1A.toInt(), widgetBgColor("no-existe"))
        assertEquals(0xFFC4C0E0.toInt(), widgetBgColor("arcadia"))
        assertEquals(WIDGET_BGS.size, WIDGET_BGS.map { it.id }.distinct().size)
    }

    @Test fun contentAlwaysReadableOnEveryBackground() {
        for (bg in WIDGET_BGS) {
            val c = widgetContentColor(bg.argb)
            assertTrue("${bg.id}: ${contrastRatio(bg.argb, c)}", contrastRatio(bg.argb, c) >= 4.5)
        }
        assertEquals(0xFFFFFFFF.toInt(), widgetContentColor(0xFF000000.toInt()))
        assertEquals(0xFF14121F.toInt(), widgetContentColor(0xFFF5F5F5.toInt()))
    }

    @Test fun luminanceAndContrastBounds() {
        assertEquals(0.0, luminance(0xFF000000.toInt()), 1e-9); assertEquals(1.0, luminance(0xFFFFFFFF.toInt()), 1e-9)
        assertEquals(21.0, contrastRatio(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 1e-6)
        assertEquals(1.0, contrastRatio(0xFF336699.toInt(), 0xFF336699.toInt()), 1e-9)
    }

    @Test fun textScaleAndAlpha() {
        assertEquals(1f, widgetTextScale("normal"), 0f); assertEquals(1f, widgetTextScale("otra"), 0f)
        assertTrue(widgetTextScale("small") < 1f && widgetTextScale("large") > 1f)
        assertEquals(0, widgetAlphaValue(-5)); assertEquals(255, widgetAlphaValue(100)); assertEquals(255, widgetAlphaValue(300)); assertEquals(127, widgetAlphaValue(50))
    }
}
