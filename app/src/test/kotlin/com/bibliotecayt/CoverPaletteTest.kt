package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverPaletteTest {
    private val RED = 0xFFE02020.toInt(); private val BLUE = 0xFF2030E0.toInt()
    private val GREEN = 0xFF20C040.toInt(); private val YELLOW = 0xFFE0D020.toInt()
    private val GREY = 0xFF808080.toInt(); private val BLACK = 0xFF000000.toInt(); private val WHITE = 0xFFFFFFFF.toInt()

    private fun img(w: Int, h: Int, f: (Int, Int) -> Int) = IntArray(w * h) { f(it % w, it / w) }
    private fun hue(c: Int) = CoverPalette.toHsv(c)[0]
    private fun v(c: Int) = CoverPalette.toHsv(c)[2]
    private fun isRedish(c: Int) = (hue(c) < 20f || hue(c) > 340f) && CoverPalette.toHsv(c)[1] > 0.4f
    private fun isBluish(c: Int) = hue(c) in 200f..260f && CoverPalette.toHsv(c)[1] > 0.4f

    @Test fun hsvRoundTrip() {
        for (c in listOf(RED, BLUE, GREEN, YELLOW, 0xFF6AED5E.toInt(), 0xFFFFBC80.toInt())) {
            val h = CoverPalette.toHsv(c)
            val back = CoverPalette.fromHsv(h[0], h[1], h[2])
            for (sh in listOf(16, 8, 0)) assertTrue(Math.abs(((c shr sh) and 0xFF) - ((back shr sh) and 0xFF)) <= 1)
        }
    }

    @Test fun backgroundsAreAlwaysReadableWithWhiteText() {
        for (c in listOf(WHITE, BLACK, YELLOW, GREEN, RED, BLUE, GREY)) {
            val t = CoverPalette.tune(c)
            assertTrue("valor ${v(t)}", v(t) in 0.24f..0.56f)
        }
    }

    @Test fun solidImageGivesTheSameFamilyEverywhere() {
        val t = CoverPalette.analyze(img(24, 24) { _, _ -> RED }, 24, 24)
        for (c in t.asList()) assertTrue(isRedish(c))
    }

    @Test fun dominantIsTheBiggestAreaNotTheMix() {
        // 75 % azul y 25 % rojo: el predominante es azul; la mezcla tira a violeta/azul pero no es solo azul
        val px = img(24, 24) { x, _ -> if (x < 18) BLUE else RED }
        val t = CoverPalette.analyze(px, 24, 24)
        assertTrue("dominante ${hue(t.dominant)}", isBluish(t.dominant))
        assertNotEquals(t.dominant, t.mix)
    }

    @Test fun dominantIgnoresLargeGreyBackgrounds() {
        // fondo gris 60 % con una figura roja 40 %: el color que "predomina" entre los colores es el rojo
        val px = img(24, 24) { x, _ -> if (x < 14) GREY else RED }
        assertTrue(isRedish(CoverPalette.dominant(px, 24, 24)))
    }

    @Test fun greyImageFallsBackToGrey() {
        val d = CoverPalette.dominant(img(24, 24) { _, _ -> GREY }, 24, 24)
        assertTrue(CoverPalette.toHsv(d)[1] < 0.2f)
    }

    @Test fun edgesFollowTheSideTheyPointTo() {
        // izquierda roja, derecha azul, arriba verde, abajo amarillo (franjas de 20 %)
        val w = 30; val h = 30
        val px = img(w, h) { x, y -> when { y < 6 -> GREEN; y >= 24 -> YELLOW; x < 6 -> RED; x >= 24 -> BLUE; else -> GREY } }
        val e = CoverPalette.edges(px, w, h)
        assertTrue("arriba", hue(e[0]) in 100f..160f)
        assertTrue("abajo", hue(e[1]) in 40f..70f)
        assertTrue("izquierda mezcla verde/amarillo/rojo con peso rojo", hue(e[2]).let { it < 90f || it > 340f })
        assertTrue("derecha", hue(e[3]).let { it in 100f..260f })
    }

    @Test fun edgesDifferWhenSidesDiffer() {
        val px = img(24, 24) { x, _ -> if (x < 12) RED else BLUE }
        val e = CoverPalette.edges(px, 24, 24)
        assertTrue(isRedish(e[2])); assertTrue(isBluish(e[3]))
    }

    @Test fun badInputGivesNeutral() {
        assertEquals(CoverPalette.NEUTRAL, CoverPalette.analyze(IntArray(0), 0, 0))
        assertEquals(CoverPalette.NEUTRAL, CoverPalette.analyze(IntArray(3), 24, 24))
    }

    @Test fun lerpEndpointsAndMiddle() {
        assertEquals(RED, CoverPalette.lerp(RED, BLUE, 0f))
        assertEquals(BLUE, CoverPalette.lerp(RED, BLUE, 1f))
        val m = CoverPalette.lerp(BLACK, WHITE, 0.5f)
        assertTrue(((m shr 16) and 0xFF) in 127..128)
        val a = CoverPalette.analyze(img(12, 12) { _, _ -> RED }, 12, 12)
        val b = CoverPalette.analyze(img(12, 12) { _, _ -> BLUE }, 12, 12)
        assertEquals(a, CoverPalette.lerp(a, b, 0f)); assertEquals(b, CoverPalette.lerp(a, b, 1f))
        assertNotEquals(a.mix, CoverPalette.lerp(a, b, 0.5f).mix)
    }

    @Test fun tonesEncodeAndDecode() {
        val t = CoverPalette.analyze(img(24, 24) { x, y -> if (x < y) RED else GREEN }, 24, 24)
        assertEquals(t, CoverTones.decode(t.encode()))
        assertNull(CoverTones.decode("1,2,3")); assertNull(CoverTones.decode(null)); assertNull(CoverTones.decode("a,b,c,d,e,f"))
    }

    @Test fun sourceValidation() {
        assertEquals(PlayerBgSource.MIX, PlayerBgSource.valid("raro"))
        assertEquals(PlayerBgSource.EDGES, PlayerBgSource.valid("edges"))
    }
}
