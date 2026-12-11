package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetPolicyCoreTest {

    @Test fun everyModeHasARuleForEveryFeature() {
        for (m in PowerMode.values()) for (f in NetFeature.values()) {
            val r = modeRule(m.id, f)
            assertTrue("${m.id}/${f.id}", r != NetRule.AUTO)
        }
    }

    @Test fun unknownModeFallsBackToNormal() {
        assertEquals(PowerMode.NORMAL, PowerMode.byId("???"))
        assertEquals(modeRule("normal", NetFeature.SEARCH), modeRule("???", NetFeature.SEARCH))
    }

    @Test fun ultraSavingTurnsOffOptionalConnections() {
        for (f in listOf(NetFeature.PREFETCH, NetFeature.LYRICS, NetFeature.COVERS, NetFeature.META,
            NetFeature.DISCOVER, NetFeature.ARTISTS, NetFeature.UPDATES))
            assertEquals(f.id, NetRule.NEVER, modeRule("ultra", f))
    }

    @Test fun essentialFeaturesWorkInEveryMode() {
        for (m in PowerMode.values()) for (f in listOf(NetFeature.SEARCH, NetFeature.STREAM, NetFeature.DOWNLOADS, NetFeature.IMAGES))
            assertTrue("${m.id}/${f.id}", modeRule(m.id, f) != NetRule.NEVER)
    }

    @Test fun userRuleBeatsModeRule() {
        val o = parseRules("lyrics=any;search=never")
        assertEquals(NetRule.ANY, effectiveRule("ultra", o, NetFeature.LYRICS))
        assertEquals(NetRule.NEVER, effectiveRule("normal", o, NetFeature.SEARCH))
        assertEquals(modeRule("saver", NetFeature.STREAM), effectiveRule("saver", o, NetFeature.STREAM))
    }

    @Test fun rulesRoundTripAndIgnoreGarbage() {
        val m = parseRules("search=wifi;;bogus=any;lyrics=zzz;=never;stream=never;images=auto")
        assertEquals(mapOf("search" to NetRule.WIFI, "stream" to NetRule.NEVER), m)
        assertEquals(m, parseRules(encodeRules(m)))
        assertEquals("", encodeRules(emptyMap()))
    }

    @Test fun allowedByNetworkType() {
        assertTrue(allowedBy(NetRule.ANY, true)); assertTrue(allowedBy(NetRule.ANY, false))
        assertFalse(allowedBy(NetRule.WIFI, true)); assertTrue(allowedBy(NetRule.WIFI, false))
        assertFalse(allowedBy(NetRule.NEVER, false)); assertFalse(allowedBy(NetRule.NEVER, true))
    }

    @Test fun streamQualityFollowsModeAndNetwork() {
        assertEquals("best", streamQualityFor("normal", false, "best", "best"))
        assertEquals("low", streamQualityFor("normal", true, "best", "low"))
        assertEquals("normal", streamQualityFor("saver", false, "best", "best"))
        assertEquals("low", streamQualityFor("saver", true, "best", "best"))
        assertEquals("low", streamQualityFor("ultra", false, "best", "best"))
        assertEquals("normal", streamQualityFor("normal", false, "weird", "weird"))
    }

    @Test fun audioFormatPickedByQuality() {
        val br = listOf(48_000, 128_000, 130_000, 256_000)
        assertEquals(0, pickAudioIndex(br, "low"))
        assertEquals(3, pickAudioIndex(br, "best"))
        assertEquals(1, pickAudioIndex(br, "normal"))
        assertEquals(-1, pickAudioIndex(emptyList(), "best"))
    }

    @Test fun smallImagesAndVisuals() {
        assertTrue(smallImagesFor("saver", false)); assertTrue(smallImagesFor("ultra", false))
        assertFalse(smallImagesFor("normal", false)); assertTrue(smallImagesFor("normal", true))
        assertTrue(reduceVisualsFor("performance")); assertTrue(reduceVisualsFor("ultra"))
        assertFalse(reduceVisualsFor("normal")); assertFalse(reduceVisualsFor("saver"))
    }

    @Test fun animationScaling() {
        assertEquals(200, scaledMs(200, 100, false))
        assertEquals(140, scaledMs(200, 70, false))
        assertEquals(0, scaledMs(200, 0, false))
        assertEquals(80, scaledMs(200, 100, true))
    }

    @Test fun imageBuckets() {
        assertEquals(160, imageBucket(100, false)); assertEquals(160, imageBucket(160, false))
        assertEquals(320, imageBucket(161, false)); assertEquals(640, imageBucket(500, false))
        assertEquals(1200, imageBucket(5000, false)); assertEquals(320, imageBucket(900, true))
        assertEquals(160, imageBucket(0, true))
    }

    @Test fun thumbSizedGoogleImages() {
        val a = "https://lh3.googleusercontent.com/abc123=w544-h544-l90-rj"
        assertEquals("https://lh3.googleusercontent.com/abc123=w160-h160-l90-rj", thumbSized(a, 160))
        val b = "https://yt3.ggpht.com/xyz=s88-c-k-c0x00ffffff-no-rj"
        assertEquals("https://yt3.ggpht.com/xyz=s320-c-k-c0x00ffffff-no-rj", thumbSized(b, 320))
        assertEquals("https://lh3.googleusercontent.com/noparams", thumbSized("https://lh3.googleusercontent.com/noparams", 160))
    }

    @Test fun thumbSizedYoutubeFrames() {
        val u = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg", thumbSized(u, 160))
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", thumbSized(u, 320))
        assertEquals(u, thumbSized(u, 640))
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg?x=1", thumbSized("https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg?x=1", 160))
        assertEquals("file:///a.jpg", thumbSized("file:///a.jpg", 160))
        assertEquals("https://example.com/a.jpg", thumbSized("https://example.com/a.jpg", 160))
    }

    @Test fun dataLedgerSumsPerModuleAndNetwork() {
        val l = DataLedger()
        l.add("20260101", "stream", true, 1000, 10)
        l.add("20260101", "stream", false, 5000, 0)
        l.add("20260102", "images", true, 300, 0)
        l.add("20260102", "images", true, -5, 0)       // negativos se ignoran
        l.add("20260102", "images", true, 0, 0)
        val one = l.totals(setOf("20260101"))
        assertEquals(1010L to 5000L, one["stream"])
        assertNull(one["images"])
        val both = l.totals(setOf("20260101", "20260102"))
        assertEquals(300L to 0L, both["images"])
    }

    @Test fun dataLedgerPersistsAndForgetsOldDays() {
        val l = DataLedger()
        l.add("20260101", "stream", true, 1000, 10)
        l.add("20260102", "lyrics", false, 7, 1)
        val text = l.encodeDay("20260101")
        val l2 = DataLedger()
        l2.loadDay(text)
        l2.loadDay("basura\n|||\na|b|m|x|y")
        assertEquals(setOf("20260101"), l2.daysPresent())
        assertEquals(1010L to 0L, l2.totals(setOf("20260101"))["stream"])
        l.dropDaysNotIn(setOf("20260102"))
        assertEquals(setOf("20260102"), l.daysPresent())
    }

    @Test fun dayKeyIsLocalDate() {
        val tz = java.util.TimeZone.getTimeZone("America/Argentina/Buenos_Aires")
        // 2026-12-06 02:30 UTC = 2026-12-05 23:30 en Buenos Aires
        val ms = java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, 11, 6, 2, 30) }.timeInMillis
        assertEquals("20261205", dayKey(ms, tz))
        assertEquals("20261206", dayKey(ms, java.util.TimeZone.getTimeZone("UTC")))
    }

    @Test fun mobileTotalTakesTheLargerOfModulesAndAndroidTotal() {
        val s = mapOf("images" to (1_000L to 5_000L), "stream" to (4_000L to 0L), "_total" to (3_000L to 0L))
        assertEquals(5_000L, mobileTotal(s))                                   // módulos: 1000 + 4000
        assertEquals(9_000L, mobileTotal(s + ("_total" to (9_000L to 0L))))    // Android informa más (yt-dlp por su cuenta)
        assertEquals(0L, mobileTotal(emptyMap()))
    }

    @Test fun dataLimitOnlyWarnsWhenSetAndReached() {
        val mb = 1024L * 1024L
        assertFalse(overDataLimit(0, 50_000 * mb))
        assertFalse(overDataLimit(500, 499 * mb))
        assertTrue(overDataLimit(500, 500 * mb))
        assertTrue(overDataLimit(1024, 2000 * mb))
    }
}
