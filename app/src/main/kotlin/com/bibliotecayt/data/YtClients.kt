package com.bibliotecayt.data

/*
 * Elección del «cliente» de YouTube que usa yt-dlp (lógica pura, probada en JVM).
 *
 * Medido en un teléfono real: la extracción normal tardaba ~26 s y UNA sola con un cliente que no pide el desafío de JavaScript ~4 s.
 * El cliente que mejor anda depende del teléfono y de la red, así que no se adivina: se prueban varios, se valida que el audio
 * realmente se pueda pedir y se usa el más rápido. Si después falla varias veces seguidas, se vuelve al método normal.
 */

/** Clientes que se prueban, de los más baratos a los más pesados (los nombres inválidos solo generan un aviso en yt-dlp). */
val CLIENT_CANDIDATES = listOf("android_vr", "tv", "web_embedded", "web_safari", "mweb", "ios")

/** Con una extracción así de rápida se deja de probar: no hace falta buscar más. */
const val GOOD_ENOUGH_MS = 9_000L

/** Fallos seguidos con el cliente elegido antes de abandonarlo. */
const val OVERRIDE_MAX_FAILS = 3

/** Pasados estos días la medición se considera vieja (YouTube cambia): conviene repetirla. */
const val CLIENT_STALE_DAYS = 14

/** Resultado de probar un cliente: tardó [ms]; [ok] = devolvió una URL de audio Y esa URL respondió. */
data class ClientProbe(val client: String, val ms: Long, val ok: Boolean, val note: String = "")

/** Solo letras minúsculas y guion bajo: el valor viaja a la línea de comandos de yt-dlp, no puede traer nada más. */
fun validClient(c: String?): Boolean = c != null && c.length in 2..24 && c.all { it in 'a'..'z' || it == '_' }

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
