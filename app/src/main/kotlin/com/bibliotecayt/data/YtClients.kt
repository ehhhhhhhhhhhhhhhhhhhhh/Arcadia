package com.bibliotecayt.data

/*
 * Elección del «cliente» de YouTube que usa yt-dlp (lógica pura, probada en JVM).
 *
 * Medido en un teléfono real: la extracción normal tardaba ~26 s y UNA sola con un cliente que no pide el desafío de JavaScript ~4 s.
 * El cliente que mejor anda depende del teléfono y de la red, así que no se adivina: se prueban varios, se valida que el audio
 * realmente se pueda pedir y se usa el más rápido. Si después falla varias veces seguidas, se vuelve al método normal.
 */

/** Clientes que se prueban, de los más baratos a los más pesados (los nombres inválidos solo generan un aviso en yt-dlp). */
// «default,-tv_samsung»: los clientes por defecto SIN tv_samsung (el que exige resolver el desafío pesado de JavaScript); lo que queda no lo necesita.
val CLIENT_CANDIDATES = listOf("default,-tv_samsung", "visionos", "tv", "web_embedded", "mweb", "web_safari", "ios")

/** Clientes que se usan en los peldaños de la escalera, en orden de preferencia inicial («default» = los de yt-dlp). */
val RUNG_POOL = listOf("default", "visionos", "web_embedded", "mweb", "tv", "ios")

/**
 * Qué clientes anduvieron o fallaron hace poco en ESTA conexión. YouTube pide «no soy un bot» según la red y el momento: un cliente que
 * ayer andaba hoy puede estar bloqueado y otro al revés, así que no se fija uno: se prueba primero el que anda y se aparta el que falló.
 */
class ClientHealth {
    private class E { var okAt = 0L; var failAt = 0L }
    private val m = HashMap<String, E>()
    @Synchronized fun ok(c: String, now: Long) { m.getOrPut(c) { E() }.okAt = now }
    @Synchronized fun fail(c: String, now: Long) { m.getOrPut(c) { E() }.failAt = now }
    /** 0 = anduvo hace poco, 1 = sin datos o datos viejos, 2 = falló hace poco. */
    @Synchronized fun clear() { m.clear() }

    @Synchronized fun rank(c: String, now: Long): Int {
        val e = m[c] ?: return 1
        return when {
            e.okAt >= e.failAt && e.okAt > 0 && now - e.okAt < 30 * 60_000L -> 0
            e.failAt > e.okAt && now - e.failAt < 10 * 60_000L -> 2
            else -> 1
        }
    }
}

/** Los clientes a usar ahora, de mejor a peor (el elegido por la medición va primero a igual salud). Sin repetidos. */
fun rungClients(tuned: String?, h: ClientHealth, now: Long, n: Int = 3): List<String> {
    val pool = (listOfNotNull(tuned?.takeIf { validClient(it) }) + RUNG_POOL).distinct()
    return pool.withIndex().sortedWith(compareBy({ h.rank(it.value, now) }, { it.index })).map { it.value }.take(n)
}

/** Con una extracción así de rápida se deja de probar: no hace falta buscar más. */
const val GOOD_ENOUGH_MS = 9_000L

/** Fallos seguidos con el cliente elegido antes de abandonarlo. */
const val OVERRIDE_MAX_FAILS = 3

/** Pasados estos días la medición se considera vieja (YouTube cambia): conviene repetirla. */
const val CLIENT_STALE_DAYS = 14

/** Resultado de probar un cliente: tardó [ms]; [ok] = devolvió una URL de audio Y esa URL respondió. */
data class ClientProbe(val client: String, val ms: Long, val ok: Boolean, val note: String = "")

/** Letras minúsculas, guion bajo, coma y guion (para «default,-tv_samsung»): el valor viaja a la línea de comandos de yt-dlp, no puede traer nada más. */
fun validClient(c: String?): Boolean =
    c != null && c.length in 2..40 && c.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == ',' || it == '-' } && c[0] != '-' && c[0] != ','

fun clientArg(client: String): String = "youtube:player_client=$client"

fun shouldStopCalibration(p: ClientProbe): Boolean = p.ok && p.ms <= GOOD_ENOUGH_MS

/** El más rápido que de verdad sirvió, y solo si le gana con claridad (30 %) al método normal; si no, null = seguir como siempre. */
fun pickClient(probes: List<ClientProbe>, baselineMs: Long): String? {
    val best = probes.filter { it.ok && validClient(it.client) }.minByOrNull { it.ms } ?: return null
    return if (best.ms <= baselineMs * 0.7) best.client else null
}

/** ¿Toca volver a medir? Nunca medido, o medido hace más de [CLIENT_STALE_DAYS] días. */
fun clientIsStale(pickedDay: Int, today: Int): Boolean = pickedDay == 0 || today - pickedDay > CLIENT_STALE_DAYS

/** Cuenta fallos seguidos con el cliente elegido; al llegar al máximo hay que abandonarlo. */
class OverrideGuard(private val max: Int = OVERRIDE_MAX_FAILS) {
    private var fails = 0
    fun ok() { fails = 0 }
    /** true = abandonar el cliente elegido y volver al método normal. */
    fun failed(): Boolean { fails++; return fails >= max }
    fun reset() { fails = 0 }
}

/** Qué hace el ciclo automático de medición en cada vuelta. */
enum class AutoTune { RUN, WAIT, STOP }

/**
 * Decide si medir ahora, esperar o dejar de intentar. Solo mide cuando hace falta (nunca medido o medición vieja), el motor lo usa,
 * hay red permitida y NADA está sonando ni resolviéndose (la medición lanza varios yt-dlp seguidos). Si se ocupa, espera y reintenta
 * unas pocas veces; si no, queda para el próximo arranque.
 */
fun autoTuneDecision(enabled: Boolean, stale: Boolean, usesYtdlp: Boolean, networkOk: Boolean, busy: Boolean, tries: Int, maxTries: Int = 6): AutoTune = when {
    !enabled || !stale || !usesYtdlp -> AutoTune.STOP
    tries >= maxTries -> AutoTune.STOP
    !networkOk || busy -> AutoTune.WAIT
    else -> AutoTune.RUN
}
