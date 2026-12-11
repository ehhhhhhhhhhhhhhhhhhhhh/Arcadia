package com.bibliotecayt.data

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoLogicTest {
    private val now = 1_800_000_000_000L
    private fun seed(id: String, artist: String, plays: Int, lastAt: Long = now) = RecoSeed(id, "t$id", artist, null, plays, lastAt)

    @Test fun seedsFollowSource() {
        val hist = listOf(seed("a", "A", 10), seed("b", "B", 5, now - 60 * 86_400_000L))
        val likes = listOf(seed("b", "B", 3, 0L), seed("c", "C", 3, 0L))
        assertEquals(listOf("a", "b", "c"), selectSeeds(hist, likes, "all", now).map { it.videoId })
        assertEquals(listOf("b", "c"), selectSeeds(hist, likes, "likes", now).map { it.videoId }.sorted())
        assertEquals(listOf("a", "b"), selectSeeds(hist, likes, "history", now).map { it.videoId })
        assertEquals(listOf("a"), selectSeeds(hist, likes, "recent", now).map { it.videoId })
        assertEquals(listOf("a", "b", "c"), selectSeeds(hist, likes, "cualquiera", now).map { it.videoId })
    }

    @Test fun seedsAreMergedAndSummed() {
        val s = selectSeeds(listOf(seed("b", "B", 5)), listOf(seed("b", "B", 3, 0L)), "all", now)
        assertEquals(1, s.size); assertEquals(8, s[0].plays)
    }

    @Test fun plansDifferByMode() {
        assertEquals(PickStyle.TOP, planFor("similar").pick)
        assertEquals(PickStyle.UNIFORM, planFor("discover").pick)
        assertEquals(PickStyle.WEIGHTED, planFor("balanced").pick)
        assertEquals(PickStyle.WEIGHTED, planFor("raro").pick)
        assertTrue(planFor("discover").newArtistsMax > planFor("similar").newArtistsMax)
    }

    @Test fun topPickIsDeterministicAndOrdered() {
        val pool = listOf("x" to 1, "y" to 9, "z" to 5)
        assertEquals(listOf("y", "z"), pickArtists(pool, 2, PickStyle.TOP, Random(1)))
        assertEquals(listOf("y", "z"), pickArtists(pool, 2, PickStyle.TOP, Random(99)))
    }

    @Test fun randomPicksNeverRepeatAndRespectK() {
        val pool = (1..10).map { "a$it" to it }
        for (style in listOf(PickStyle.WEIGHTED, PickStyle.UNIFORM)) {
            val r = pickArtists(pool, 4, style, Random(7))
            assertEquals(4, r.size); assertEquals(4, r.toSet().size)
        }
        assertEquals(3, pickArtists(listOf("a" to 1, "b" to 1, "c" to 1), 5, PickStyle.UNIFORM, Random(3)).size)
        assertEquals(emptyList<String>(), pickArtists(emptyList<Pair<String, Int>>(), 3, PickStyle.WEIGHTED, Random(3)))
    }

    @Test fun uniformPickGivesRarelyHeardArtistsAChance() {
        val pool = listOf("fan" to 1000, "rare" to 1)
        var rareFirst = 0
        for (i in 0 until 400) if (pickArtists(pool, 1, PickStyle.UNIFORM, Random(i)).first() == "rare") rareFirst++
        assertTrue("uniforme debería dar ~50%: $rareFirst", rareFirst in 140..260)
        var rareW = 0
        for (i in 0 until 400) if (pickArtists(pool, 1, PickStyle.WEIGHTED, Random(i)).first() == "rare") rareW++
        assertTrue(rareW < rareFirst)
    }

    @Test fun noveltyFilters() {
        assertTrue(passesNovelty("any", true, true))
        assertFalse(passesNovelty("unseen", true, false))
        assertTrue(passesNovelty("unseen", false, true))
        assertFalse(passesNovelty("newArtists", false, true))
        assertTrue(passesNovelty("newArtists", true, false))
        assertTrue(passesNovelty("x", true, true))
    }

    @Test fun similarPutsKnownFirst() {
        val items = listOf("n1", "k1", "n2", "k2", "k3")
        val out = arrangeByNovelty(items, { it.startsWith("k") }, planFor("similar"), 4)
        assertEquals(listOf("k1", "k2", "k3", "n1"), out)
    }

    @Test fun discoverPutsNewFirstAndCapsKnown() {
        val items = listOf("k1", "n1", "k2", "n2", "k3", "k4", "k5", "k6")
        val out = arrangeByNovelty(items, { it.startsWith("k") }, planFor("discover"), 8)
        assertEquals(listOf("n1", "n2"), out.take(2))
        assertEquals(2 + 2, out.size)               // 25% de 8 = 2 conocidas como máximo
        assertEquals(2, out.count { it.startsWith("k") })
    }

    @Test fun balancedOnlyTrims() {
        assertEquals(listOf(1, 2, 3), arrangeByNovelty(listOf(1, 2, 3, 4), { it > 2 }, planFor("balanced"), 3))
    }

    @Test fun sectionsToggle() {
        assertTrue(recoSectionOn("", "mix"))
        assertEquals("mix", toggleRecoSection("", "mix", false))
        assertFalse(recoSectionOn("mix", "mix"))
        assertEquals("", toggleRecoSection("mix", "mix", true))
        assertEquals("mix,top", toggleRecoSection("top", "mix", false))
        assertEquals("", toggleRecoSection("", "inventada", false))
    }

    @Test fun staleness() {
        assertTrue(recoStale(12, 0L, now, false))                       // nunca se armó
        assertFalse(recoStale(12, now - 3_600_000L, now, true))
        assertTrue(recoStale(12, now - 13 * 3_600_000L, now, true))
        assertFalse(recoStale(0, 0L, now, true))                        // solo a mano
        assertTrue(recoStale(0, 0L, now, false))                        // pero si está vacío se arma una vez
    }
}
