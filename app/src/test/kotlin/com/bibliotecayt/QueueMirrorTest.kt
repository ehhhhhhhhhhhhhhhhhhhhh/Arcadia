package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** Simula la cola real (la del servicio) con sus propias órdenes, y la pantalla con QueueMirror. */
class QueueMirrorTest {
    private fun mirror(vararg ids: String): QueueMirror<String> =
        QueueMirror<String> { it }.also { it.reconcile(ids.toList(), 0, 0L) }

    private fun QueueMirror<String>.ids() = rows().map { it.item }

    @Test fun touchKeepsTheLocalCopyOverTheRealQueueWhileDragging() {
        val m = mirror("a", "b", "c", "d")
        assertTrue(m.move(3, 0, 1_000L))
        // pasado el plazo sin tocar, la cola real (sin el cambio) pisaría la copia
        assertFalse(m.isDirty(1_000L + QueueMirror.GRACE_MS + 50))
        m.touch(5_000L)                                   // se sigue arrastrando
        assertFalse(m.reconcile(listOf("a", "b", "c", "d"), 0, 5_000L + 400L))
        assertEquals(listOf("d", "a", "b", "c"), m.ids())
    }

    @Test fun startsFromTheRealQueueAndTracksTheCurrentSong() {
        val m = QueueMirror<String> { it }
        assertTrue(m.reconcile(listOf("a", "b", "c"), 1, 0L))
        assertEquals(listOf("a", "b", "c"), m.ids())
        assertEquals(1, m.currentIndex())
        assertEquals(m.rows()[1].uid, m.currentUid)
    }

    @Test fun uidsAreStableAcrossMovesAndFollowTheirSong() {
        val m = mirror("a", "b", "c", "d")
        val uidA = m.rows()[0].uid
        assertTrue(m.move(0, 3, 100L))
        assertEquals(listOf("b", "c", "d", "a"), m.ids())
        assertEquals(3, m.indexOf(uidA))
    }

    @Test fun twoFastMovesAreAppliedInOrderAndNothingIsLost() {
        val real = mutableListOf("a", "b", "c", "d", "e")
        val m = mirror(*real.toTypedArray())
        // el usuario mueve dos veces seguidas; las órdenes viajan a la cola real en el mismo orden
        assertTrue(m.move(0, 2, 10L)); real.add(2, real.removeAt(0))
        assertTrue(m.move(4, 1, 20L)); real.add(1, real.removeAt(4))
        assertEquals(real, m.ids())
        // la cola real avisa el estado INTERMEDIO (solo con la 1.ª orden aplicada): se ignora
        assertFalse(m.reconcile(listOf("b", "c", "a", "d", "e"), 0, 30L))
        assertEquals(real, m.ids())
        // y después el final: coincide y queda confirmado
        m.reconcile(real, 0, 40L)
        assertFalse(m.isDirty(41L))
        assertEquals(real, m.ids())
    }

    @Test fun movingTheSameRowTwiceKeepsItsIdentity() {
        val m = mirror("a", "b", "c")
        val uid = m.rows()[2].uid
        m.move(2, 0, 1L)                                  // c, a, b
        m.move(0, 1, 2L)                                  // a, c, b
        assertEquals(listOf("a", "c", "b"), m.ids())
        assertEquals(uid, m.rows()[1].uid)
    }

    @Test fun duplicateSongsAreIndependentRows() {
        val m = mirror("a", "b", "a")
        val u0 = m.rows()[0].uid; val u2 = m.rows()[2].uid
        assertTrue(u0 != u2)
        m.remove(0, 5L)
        assertEquals(listOf("b", "a"), m.ids())
        assertEquals(u2, m.rows()[1].uid)            // se quitó la primera copia, no la segunda
    }

    @Test fun removeReturnsTheRowAndCurrentMovesOn() {
        val m = mirror("a", "b", "c")
        m.reconcile(listOf("a", "b", "c"), 1, 1L)
        val removed = m.remove(1, 10L)!!
        assertEquals("b", removed.item)
        assertEquals(listOf("a", "c"), m.ids())
        assertEquals(1, m.currentIndex())             // pasa a "c"
        assertNull(m.remove(9, 11L))
    }

    @Test fun badPositionsDoNothing() {
        val m = mirror("a", "b")
        assertFalse(m.move(0, 5, 1L)); assertFalse(m.move(-1, 0, 1L)); assertFalse(m.move(1, 1, 1L))
        assertFalse(m.isDirty(2L))
        assertEquals(listOf("a", "b"), m.ids())
    }

    @Test fun realQueueWinsAfterTheGraceTimeWhenItDiffers() {
        val m = mirror("a", "b", "c")
        m.move(0, 2, 100L)                                           // la orden se perdió: la cola real sigue igual
        assertFalse(m.reconcile(listOf("a", "b", "c"), 0, 200L))     // dentro del plazo se ignora
        assertTrue(m.reconcile(listOf("a", "b", "c"), 0, 100L + QueueMirror.GRACE_MS + 1))
        assertEquals(listOf("a", "b", "c"), m.ids())
    }

    @Test fun appendedSongsKeepTheExistingIdentities() {
        val m = mirror("a", "b")
        val ua = m.rows()[0].uid; val ub = m.rows()[1].uid
        assertTrue(m.reconcile(listOf("a", "b", "c", "d"), 0, 1_000_000L))      // cola infinita agrega al final
        assertEquals(ua, m.rows()[0].uid); assertEquals(ub, m.rows()[1].uid)
        assertEquals(4, m.size)
        assertEquals(4, m.rows().map { it.uid }.toSet().size)
    }

    @Test fun insertedSongInTheMiddleKeepsTheRest() {
        val m = mirror("a", "b", "c")
        val ub = m.rows()[1].uid; val uc = m.rows()[2].uid
        m.reconcile(listOf("a", "x", "b", "c"), 0, 1_000_000L)                  // "tocar a continuación"
        assertEquals(ub, m.rows()[2].uid); assertEquals(uc, m.rows()[3].uid)
    }

    @Test fun refreshesItemDataWithoutChangingIdentities() {
        val m = QueueMirror<Pair<String, String>> { it.first }
        m.reconcile(listOf("a" to "sin portada", "b" to "x"), 0, 0L)
        val ua = m.rows()[0].uid
        m.reconcile(listOf("a" to "con portada", "b" to "x"), 0, 10L)
        assertEquals("con portada", m.rows()[0].item.second)
        assertEquals(ua, m.rows()[0].uid)
    }

    /** Muchas operaciones al azar y muy seguidas: la copia y la cola real tienen que terminar idénticas, sin pérdidas ni duplicados. */
    @Test fun fuzzFastOperationsNeverLoseOrDuplicate() {
        for (seed in 1..60) {
            val rnd = Random(seed.toLong())
            val real = (1..12).map { "s$it" }.toMutableList()
            val m = mirror(*real.toTypedArray())
            var now = 0L
            val expectedMulti = HashMap<String, Int>().also { mm -> real.forEach { mm[it] = 1 } }
            repeat(80) {
                now += rnd.nextInt(40)                                           // todo dentro del plazo: muy seguido
                when (rnd.nextInt(4)) {
                    0, 1 -> if (real.size >= 2) {
                        val a = rnd.nextInt(real.size); val b = rnd.nextInt(real.size)
                        if (m.move(a, b, now)) real.add(b, real.removeAt(a))
                    }
                    2 -> if (real.size > 3) {
                        val i = rnd.nextInt(real.size)
                        val r = m.remove(i, now)!!
                        assertEquals(real.removeAt(i), r.item)
                        expectedMulti[r.item] = expectedMulti[r.item]!! - 1
                    }
                    else -> {                                                    // aviso intermedio de la cola real: se ignora o coincide
                        val stale = real.toMutableList().also { if (it.size > 2) it.add(0, it.removeAt(it.size - 1)) }
                        if (m.isDirty(now)) m.reconcile(stale, 0, now)      // un aviso viejo solo puede llegar si hay una orden en curso
                    }
                }
                assertEquals("semilla $seed", real, m.ids())
            }
            // al final llega el estado real y todo coincide
            m.reconcile(real, 0, now + 10)
            assertEquals(real, m.ids())
            assertEquals(real.size, m.rows().map { it.uid }.toSet().size)       // identificadores únicos
            assertEquals(real.toSet(), m.ids().toSet())
        }
    }
}
