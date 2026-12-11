package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class FroomLogicTest {
    private val tz = TimeZone.getTimeZone("America/Argentina/Buenos_Aires")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long =
        Calendar.getInstance(tz).apply { clear(); set(y, m - 1, d, h, min, 0) }.timeInMillis

    @Test fun weekStartsOnMonday() {
        // miércoles 9 de diciembre de 2026 → lunes 7
        val r = froomRange(FroomPeriod.WEEK, at(2026, 12, 9), tz)!!
        assertEquals(at(2026, 12, 7, 0), r.first)
        // un domingo todavía pertenece a la semana que empezó el lunes anterior
        assertEquals(at(2026, 12, 7, 0), froomRange(FroomPeriod.WEEK, at(2026, 12, 13, 23, 30), tz)!!.first)
        assertEquals(at(2026, 12, 14, 0), froomRange(FroomPeriod.WEEK, at(2026, 12, 14, 0, 5), tz)!!.first)
    }

    @Test fun monthsAndYearsFollowTheCalendar() {
        val now = at(2026, 3, 15)
        assertEquals(at(2026, 3, 1, 0), froomRange(FroomPeriod.MONTH, now, tz)!!.first)
        assertEquals(at(2026, 2, 1, 0) to at(2026, 3, 1, 0), froomRange(FroomPeriod.LAST_MONTH, now, tz))
        assertEquals(at(2026, 1, 1, 0), froomRange(FroomPeriod.YEAR, now, tz)!!.first)
        assertEquals(at(2025, 1, 1, 0) to at(2026, 1, 1, 0), froomRange(FroomPeriod.LAST_YEAR, now, tz))
        assertEquals(at(2025, 12, 1, 0) to at(2026, 1, 1, 0), froomRange(FroomPeriod.LAST_MONTH, at(2026, 1, 3), tz))
        assertNull(froomRange(FroomPeriod.ALL, now, tz))
        assertEquals(FroomPeriod.ALL, FroomPeriod.of("cualquiera")); assertEquals(FroomPeriod.YEAR, FroomPeriod.of("year"))
    }

    @Test fun logWithinUsesHalfOpenRange() {
        val log = listOf(100L, 200L, 300L)
        assertEquals(2, logWithin(log, 100L to 300L) { it }.size)
        assertEquals(3, logWithin(log, null) { it }.size)
        assertEquals(1, logWithin(log, 300L to Long.MAX_VALUE) { it }.size)
    }

    @Test fun offersMonthlyThenYearly() {
        // 2 de noviembre: se ofrece octubre; ya avisado → nada
        val o = froomOffer(at(2026, 11, 2), tz, 0)!!
        assertEquals(FroomPeriod.LAST_MONTH, o.period); assertEquals(202610, o.key); assertEquals("Tu resumen de octubre", o.title)
        assertNull(froomOffer(at(2026, 11, 20), tz, 202610))
        assertEquals(202611, froomOffer(at(2026, 12, 1), tz, 202610)!!.key)
        // desde el 20 de diciembre: el anual
        val y = froomOffer(at(2026, 12, 20), tz, 202611)!!
        assertEquals(FroomPeriod.YEAR, y.period); assertEquals(202613, y.key); assertEquals("Tu resumen de 2026", y.title)
        assertNull(froomOffer(at(2026, 12, 28), tz, 202613))
        // en enero: ya se avisó el anual (202613), no se repite el mensual de diciembre (202612)
        assertNull(froomOffer(at(2027, 1, 5), tz, 202613))
        assertEquals(202701, froomOffer(at(2027, 2, 1), tz, 202613)!!.key)
        // si en enero no se había avisado el anual, se ofrece el del año pasado
        val ly = froomOffer(at(2027, 1, 5), tz, 202611)!!
        assertEquals(FroomPeriod.LAST_YEAR, ly.period); assertEquals("Tu resumen de 2026", ly.title)
    }

    @Test fun frameTimelineHoldsAndFades() {
        val cards = 3; val sec = 2f; val fade = 0.5f; val fps = 10
        assertEquals(60, froomFrameCount(cards, sec, fps))
        assertEquals(VFrame(0, 0, 0f), froomFrame(0, cards, sec, fade, fps))
        val f = froomFrame(16, cards, sec, fade, fps)        // t = 1,6 s: faltan 0,4 s
        assertEquals(0, f.card); assertEquals(1, f.next); assertEquals(0.2f, f.mix, 0.001f)
        assertEquals(VFrame(1, 1, 0f), froomFrame(20, cards, sec, fade, fps))
        // el último cartel no se funde con nada
        val last = froomFrame(59, cards, sec, fade, fps)
        assertEquals(2, last.card); assertEquals(2, last.next); assertEquals(0f, last.mix, 0f)
        // sin fundido: cortes directos
        assertEquals(0f, froomFrame(19, cards, sec, 0f, fps).mix, 0f)
        assertEquals(VFrame(0, 0, 0f), froomFrame(5, 0, sec, fade, fps))
        assertEquals(1, froomFrameCount(0, 3f))
    }

    @Test fun everyFrameIsValidForRealisticSettings() {
        val n = froomFrameCount(7, 4f)
        for (i in 0 until n) {
            val f = froomFrame(i, 7, 4f, 0.5f)
            assertTrue(f.card in 0..6 && f.next in 0..6 && f.mix in 0f..1f)
        }
    }

    @Test fun videoSizesAreEvenAndVertical() {
        assertEquals(720 to 1280, froomVideoSize(720)); assertEquals(1080 to 1920, froomVideoSize(1080))
        val (w, h) = froomVideoSize(541)
        assertTrue(w % 2 == 0 && h % 2 == 0 && h > w)
    }

    @Test fun yuvConversionMatchesVideoRange() {
        fun y(c: Int) = rgbToYuv(c) shr 16 and 0xFF
        fun u(c: Int) = rgbToYuv(c) shr 8 and 0xFF
        fun v(c: Int) = rgbToYuv(c) and 0xFF
        val white = 0xFFFFFFFF.toInt(); val black = 0xFF000000.toInt(); val red = 0xFFFF0000.toInt(); val blue = 0xFF0000FF.toInt()
        assertEquals(235, y(white)); assertEquals(16, y(black))
        assertTrue(Math.abs(u(white) - 128) <= 1 && Math.abs(v(white) - 128) <= 1)
        assertTrue(v(red) > 200 && u(red) < 128)
        assertTrue(u(blue) > 200 && v(blue) < 128)
        for (c in listOf(white, black, red, blue, 0xFF123456.toInt())) { val p = rgbToYuv(c); assertTrue((p shr 16 and 0xFF) in 16..235) }
    }

    @Test fun motionRules() {
        assertFalse(reduceMotion(false, 1f, false)); assertTrue(reduceMotion(true, 1f, false))
        assertTrue(reduceMotion(false, 0f, false)); assertTrue(reduceMotion(false, 1f, true))
        assertEquals(5000L, storyAdvanceMs(true, false)); assertEquals(0L, storyAdvanceMs(false, false)); assertEquals(0L, storyAdvanceMs(true, true))
    }

    @Test fun historyCsvEscapesAndSorts() {
        fun l(t: Long, title: String, artist: String, album: String?) = HistoryRow(t, title, artist, album, 200, "id,1")
        val csv = historyCsv(listOf(l(at(2026, 5, 2), "Dos \"comillas\"", "B", null), l(at(2026, 5, 1), "Hola, mundo", "A", "Álbum")), tz)
        val lines = csv.trimEnd().split('\n')
        assertEquals("fecha,titulo,artista,album,duracion_seg,id", lines[0])
        assertEquals("2026-05-01 12:00:00,\"Hola, mundo\",A,Álbum,200,\"id,1\"", lines[1])
        assertEquals("2026-05-02 12:00:00,\"Dos \"\"comillas\"\"\",B,,200,\"id,1\"", lines[2])
        assertNotNull(lines.getOrNull(2)); assertEquals(3, lines.size)
    }
}
