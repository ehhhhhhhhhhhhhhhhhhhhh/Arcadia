package com.bibliotecayt.data

/**
 * Regula el ritmo de las descargas cuando YouTube pide «verificá que no sos un robot» (pasa al bajar listas enteras: cientos de
 * extracciones seguidas desde la misma conexión). En vez de fallar todas, la cola se frena sola:
 *  - tras un aviso anti-bot, nadie arranca durante una espera que crece (20 s, 40 s, 80 s… hasta 3 min);
 *  - mientras haya avisos recientes se baja de a una canción y con una pausa entre una y otra;
 *  - cada canción bajada con éxito relaja el freno; las canciones con aviso vuelven a la cola (no quedan como error).
 */
class DownloadGovernor(private val now: () -> Long = System::currentTimeMillis) {
    private var strikes = 0
    private var blockedUntil = 0L
    private var lastStrikeAt = 0L
    private var lastStartAt = 0L

    /** Registra un aviso anti-bot. Devuelve cuántos ms se frena la cola. */
    @Synchronized fun onBotWall(): Long {
        strikes = (strikes + 1).coerceAtMost(MAX_STRIKES)
        lastStrikeAt = now()
        val wait = (BASE_WAIT_MS shl (strikes - 1)).coerceAtMost(MAX_WAIT_MS)
        blockedUntil = maxOf(blockedUntil, now() + wait)
        return wait
    }

    @Synchronized fun onSuccess() { if (strikes > 0) strikes-- ; if (strikes == 0) blockedUntil = 0L }

    /** Cuánto falta para poder arrancar otra descarga (0 = ya). Incluye la pausa entre arranques cuando hay avisos recientes. */
    @Synchronized fun waitMs(): Long {
        val t = now()
        val cool = (blockedUntil - t).coerceAtLeast(0L)
        val gap = if (underPressure(t)) (lastStartAt + START_GAP_MS - t).coerceAtLeast(0L) else 0L
        return maxOf(cool, gap)
    }

    @Synchronized fun markStart() { lastStartAt = now() }

    /** Descargas a la vez permitidas: lo configurado, salvo que haya avisos recientes (entonces 1). */
    @Synchronized fun maxParallel(configured: Int): Int = if (underPressure(now())) 1 else configured.coerceAtLeast(1)

    private fun underPressure(t: Long) = strikes > 0 && t - lastStrikeAt < PRESSURE_WINDOW_MS

    @Synchronized fun strikes() = strikes

    companion object {
        const val BASE_WAIT_MS = 20_000L
        const val MAX_WAIT_MS = 180_000L
        const val MAX_STRIKES = 6
        const val START_GAP_MS = 4_000L
        const val PRESSURE_WINDOW_MS = 10 * 60_000L
        /** Cuántas veces puede volver a la cola una misma canción por avisos anti-bot antes de darla por fallada. */
        const val MAX_REQUEUES = 12
    }
}

/** Texto de la nota de una canción que vuelve a la cola por el aviso anti-bot. */
fun botWallRequeueNote(waitMs: Long): String =
    "YouTube pidió verificación: la cola se frena y reintenta sola en ${((waitMs + 999) / 1000).coerceAtLeast(1)} s"
