package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class PlaybackRecoveryTest {
    private fun step(kind: FailKind, n: Int, max: Int = 4, next: Boolean = true, skip: Boolean = true, online: Boolean = true) =
        recoverStep(kind, n, max, next, skip, online, "Tema")

    @Test fun networkBlipRetriesSameUrlFirstThenRefreshesThenYtDlp() {
        assertEquals(RecoverAction.RETRY_SAME, step(FailKind.NETWORK, 1).action)
        assertEquals(RecoverAction.REFRESH_URL, step(FailKind.NETWORK, 2).action)
        assertEquals(RecoverAction.YTDLP, step(FailKind.NETWORK, 3).action)
        assertEquals(RecoverAction.YTDLP, step(FailKind.NETWORK, 4).action)
    }

    @Test fun expiredUrlIsRefreshedRightAway() {
        assertEquals(RecoverAction.REFRESH_URL, step(FailKind.EXPIRED, 1).action)
        assertEquals(0L, step(FailKind.EXPIRED, 1).delayMs)
    }

    @Test fun neverSkipsBeforeUsingAllAttempts() {
        for (n in 1..4) assertNotEquals("intento $n", RecoverAction.SKIP_NEXT, step(FailKind.EXPIRED, n).action)
        assertEquals(RecoverAction.SKIP_NEXT, step(FailKind.EXPIRED, 5).action)
    }

    @Test fun skipAlwaysComesWithAMessage() {
        val d = step(FailKind.EXPIRED, 5)
        assertNotNull(d.message)
        assertTrue(d.message!!.contains("Tema"))
        assertTrue(d.message!!.contains("siguiente"))
    }

    @Test fun withAutoSkipOffItStopsAndLetsTheUserChoose() {
        val d = step(FailKind.EXPIRED, 5, skip = false)
        assertEquals(RecoverAction.STOP, d.action)
        assertTrue(d.message!!.contains("reintentar"))
    }

    @Test fun lastSongStopsInsteadOfSkipping() {
        assertEquals(RecoverAction.STOP, step(FailKind.EXPIRED, 5, next = false).action)
    }

    @Test fun offlineDoesNotBurnAttempts() {
        val d = step(FailKind.NETWORK, 9, online = false)
        assertEquals(RecoverAction.WAIT_NETWORK, d.action)
        assertTrue(d.message!!.contains("conexión"))
        assertEquals(RecoverAction.WAIT_NETWORK, step(FailKind.TIMEOUT, 1, online = false).action)
    }

    @Test fun localFileIsNotRetried() {
        assertEquals(RecoverAction.SKIP_NEXT, step(FailKind.LOCAL_FILE, 1).action)
        assertEquals(RecoverAction.STOP, step(FailKind.LOCAL_FILE, 1, skip = false).action)
    }

    @Test fun cacheIsOnlyPurgedForCorruptData() {
        assertFalse(step(FailKind.NETWORK, 2).purgeCache)
        assertFalse(step(FailKind.EXPIRED, 3).purgeCache)
        assertTrue(step(FailKind.BAD_DATA, 1).purgeCache)      // 6.4: caché mezclada o dañada se limpia ya en el primer intento
        assertTrue(step(FailKind.BAD_DATA, 2).purgeCache)
        assertTrue(step(FailKind.INCOMPATIBLE, 1).purgeCache)     // lo que no se pudo leer no puede quedar en la caché
    }

    @Test fun maxAttemptsIsClamped() {
        assertEquals(RecoverAction.SKIP_NEXT, recoverStep(FailKind.EXPIRED, 2, 0, true, true, true).action)   // 0 → 1
        assertNotEquals(RecoverAction.SKIP_NEXT, recoverStep(FailKind.EXPIRED, 8, 99, true, true, true).action) // 99 → 8
    }

    @Test fun backoffGrowsAndIsCapped() {
        assertEquals(0L, backoffMs(1))
        assertTrue(backoffMs(2) < backoffMs(3))
        assertTrue(backoffMs(3) < backoffMs(4))
        assertEquals(backoffMs(4), backoffMs(20))
    }

    @Test fun stallKeepsWaitingWhileThereIsProgressOrResolving() {
        assertEquals(StallVerdict.KEEP_WAITING, stallVerdict(3_000, 40_000, resolving = false, online = true, started = false))
        assertEquals(StallVerdict.KEEP_WAITING, stallVerdict(20_000, 25_000, resolving = true, online = true, started = false))
        assertEquals(StallVerdict.RETRY, stallVerdict(RESOLVE_LIMIT_MS + 1_000, RESOLVE_LIMIT_MS + 1_000, resolving = true, online = true, started = false))
    }

    @Test fun stallLimitsDependOnStartVersusMidSong() {
        assertEquals(StallVerdict.RETRY, stallVerdict(START_LIMIT_MS, START_LIMIT_MS, false, true, started = false))
        assertEquals(StallVerdict.KEEP_WAITING, stallVerdict(START_LIMIT_MS, START_LIMIT_MS, false, true, started = true))
        assertEquals(StallVerdict.RETRY, stallVerdict(MIDSONG_LIMIT_MS, MIDSONG_LIMIT_MS, false, true, started = true))
    }

    @Test fun offlineWaitsThenGivesUp() {
        assertEquals(StallVerdict.WAIT_OFFLINE, stallVerdict(60_000, 60_000, false, online = false, started = true))
        assertEquals(StallVerdict.GIVE_UP_OFFLINE, stallVerdict(100_000, OFFLINE_GIVEUP_MS, false, online = false, started = true))
    }

    @Test fun attemptsResetOnlyAfterRealPlayback() {
        assertFalse(shouldResetAttempts(0))
        assertFalse(shouldResetAttempts(HEALTHY_PLAY_MS - 1))
        assertTrue(shouldResetAttempts(HEALTHY_PLAY_MS))
    }

    @Test fun botWallStopsWithoutRetryLoopAndRestrictedSkips() {
        for (n in 1..5) {
            val d = step(FailKind.BLOCKED, n)
            assertEquals("intento $n", RecoverAction.STOP, d.action)
            assertTrue(d.message!!.contains("verificación"))
        }
        assertEquals(RecoverAction.SKIP_NEXT, recoverStep(FailKind.RESTRICTED, 1, 3, true, true, true, "x").action)
        assertEquals(RecoverAction.STOP, recoverStep(FailKind.RESTRICTED, 1, 3, true, false, true, "x").action)
    }

    @Test fun watchdogNeverCutsAResolutionThatIsStillWithinTheResolverBudget() {
        // el resolvedor se rinde solo a los 150 s: el vigilante debe esperar más que eso (antes cortaba a los 110 s y reiniciaba todo)
        assertTrue(RESOLVE_LIMIT_MS > ResolvePlan.deadlineMs(EngineMode.YTDLP) + 10_000L)
        assertEquals(StallVerdict.KEEP_WAITING, stallVerdict(ResolvePlan.deadlineMs(EngineMode.YTDLP), ResolvePlan.deadlineMs(EngineMode.YTDLP), true, true, false))
    }
}
