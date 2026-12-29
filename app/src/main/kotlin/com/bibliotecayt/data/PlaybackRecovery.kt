package com.bibliotecayt.data

/*
 * Recuperación de la reproducción (parte pura, se prueba en la JVM).
 *
 * Reglas:
 *  - Una falla se reintenta en escalera antes de descartar la canción: mismo enlace → enlace nuevo → yt-dlp (y caché limpia
 *    solo si los datos guardados están corruptos).
 *  - Nunca se salta de canción en silencio: siempre se avisa, y con "saltar automáticamente" apagado se espera al usuario.
 *  - Sin conexión no se gastan intentos: se espera a que vuelva la red (con un tope para no quedar colgado para siempre).
 *  - Una espera larga no es una falla si hay progreso (el buffer crece) o si todavía se está resolviendo el enlace.
 */

enum class FailKind { NETWORK, TIMEOUT, EXPIRED, BAD_DATA, INCOMPATIBLE, LOCAL_FILE, BLOCKED, RESTRICTED, OTHER }

enum class RecoverAction { RETRY_SAME, REFRESH_URL, YTDLP, WAIT_NETWORK, SKIP_NEXT, STOP }

data class RecoverDecision(
    val action: RecoverAction,
    val delayMs: Long = 0L,
    /** Vaciar lo guardado de esta canción en la caché (solo cuando los datos están corruptos). */
    val purgeCache: Boolean = false,
    /** Aviso para el usuario (null = nada que decir todavía). */
    val message: String? = null
)

/** Espera (ms) antes del intento n (1, 2, 3…): crece y se corta en 6 s. */
fun backoffMs(attempt: Int): Long = when {
    attempt <= 1 -> 0L
    attempt == 2 -> 1_200L
    attempt == 3 -> 2_500L
    else -> 4_500L
}

/**
 * Qué hacer después de una falla.
 * @param attempt número de falla seguida de esta canción (1 = la primera).
 * @param maxAttempts cuántos intentos se hacen antes de rendirse (se acota entre 1 y 8).
 */
fun recoverStep(kind: FailKind, attempt: Int, maxAttempts: Int, hasNext: Boolean, autoSkip: Boolean, online: Boolean, title: String = ""): RecoverDecision {
    val max = maxAttempts.coerceIn(1, 8)
    val name = if (title.isBlank()) "la canción" else "«$title»"
    // Un archivo local ilegible no mejora reintentando.
    if (kind == FailKind.LOCAL_FILE) return giveUp(name, "no se pudo leer el archivo", hasNext, autoSkip)
    // YouTube pide verificación («no soy un bot») para esta conexión: la escalera de yt-dlp ya probó varios clientes y repetirla no cambia nada.
    // Reintentar en bucle solo gasta batería y datos: se avisa con claridad y se espera al usuario (el botón «Reintentar» sigue disponible).
    if (kind == FailKind.BLOCKED) return RecoverDecision(RecoverAction.STOP, 0L, message =
        "YouTube está pidiendo verificación («no soy un bot») para $name desde esta conexión. No es un problema de la app ni de tu teléfono: " +
        "probá con otra red (Wi-Fi o datos móviles), esperá un rato o tocá Reintentar.")
    // Un video restringido (edad, privado, región) no mejora reintentando: se pasa a la siguiente si está permitido.
    if (kind == FailKind.RESTRICTED) return giveUp(name, reasonOf(kind), hasNext, autoSkip)
    // Sin red no se gastan intentos.
    if ((kind == FailKind.NETWORK || kind == FailKind.TIMEOUT) && !online) {
        return RecoverDecision(RecoverAction.WAIT_NETWORK, 3_000L, message = "Sin conexión. Espero a que vuelva para seguir con $name…")
    }
    if (attempt > max) return giveUp(name, reasonOf(kind), hasNext, autoSkip)
    val step = when {
        attempt == 1 && (kind == FailKind.NETWORK || kind == FailKind.TIMEOUT) -> RecoverAction.RETRY_SAME   // corte momentáneo: mismo enlace
        kind == FailKind.INCOMPATIBLE -> RecoverAction.YTDLP                                                // otro formato: peldaño «compatible» de yt-dlp
        attempt == 1 -> RecoverAction.REFRESH_URL                                                         // enlace vencido o rechazado
        attempt == 2 -> RecoverAction.REFRESH_URL
        else -> RecoverAction.YTDLP
    }
    // datos corruptos o que el reproductor no puede leer: lo guardado se tira, si no el reintento vuelve a leer lo mismo
    val purge = kind == FailKind.BAD_DATA || kind == FailKind.INCOMPATIBLE
    val msg = if (attempt == 1) "Reintentando $name…" else "Reintentando $name (intento $attempt de $max)…"
    return RecoverDecision(step, backoffMs(attempt), purge, msg)
}

private fun reasonOf(kind: FailKind): String = when (kind) {
    FailKind.NETWORK -> "falló la conexión"
    FailKind.TIMEOUT -> "tardó demasiado en responder"
    FailKind.EXPIRED -> "el enlace de audio ya no sirve"
    FailKind.BAD_DATA -> "el audio llegó dañado"
    FailKind.INCOMPATIBLE -> "el formato de audio no es compatible"
    FailKind.LOCAL_FILE -> "no se pudo leer el archivo"
    FailKind.BLOCKED -> "YouTube pide verificación desde esta conexión"
    FailKind.RESTRICTED -> "YouTube restringe este video"
    FailKind.OTHER -> "hubo un error de reproducción"
}

private fun giveUp(name: String, reason: String, hasNext: Boolean, autoSkip: Boolean): RecoverDecision =
    if (hasNext && autoSkip) RecoverDecision(RecoverAction.SKIP_NEXT, 0L, message = "No pude reproducir $name ($reason). Paso a la siguiente.")
    else RecoverDecision(RecoverAction.STOP, 0L, message = "No pude reproducir $name ($reason). Podés reintentar o pasar a la siguiente.")

enum class StallVerdict { KEEP_WAITING, RETRY, WAIT_OFFLINE, GIVE_UP_OFFLINE }

const val START_LIMIT_MS = 12_000L          // arranque sin avances
const val MIDSONG_LIMIT_MS = 15_000L        // cortes a mitad de canción sin avances
const val RESOLVE_LIMIT_MS = 170_000L       // mientras se resuelve el enlace: SIEMPRE mayor que el tope del resolvedor (150 s), si no el vigilante cortaba una resolución en curso y reiniciaba todo (el «bucle de reintentos»)
const val OFFLINE_GIVEUP_MS = 90_000L       // tope de espera sin red

/**
 * ¿La canción está "cargando" de más?
 * @param noProgressMs tiempo desde el último avance (el buffer creció, terminó de resolverse el enlace o empezó a sonar).
 * @param totalWaitMs tiempo total desde que empezó a cargar.
 * @param resolving todavía se está obteniendo el enlace de audio.
 * @param started la canción ya llegó a sonar alguna vez (es un corte a mitad de canción, no el arranque).
 */
fun stallVerdict(noProgressMs: Long, totalWaitMs: Long, resolving: Boolean, online: Boolean, started: Boolean): StallVerdict {
    if (!online) return if (totalWaitMs >= OFFLINE_GIVEUP_MS) StallVerdict.GIVE_UP_OFFLINE else StallVerdict.WAIT_OFFLINE
    val limit = when {
        resolving -> RESOLVE_LIMIT_MS
        started -> MIDSONG_LIMIT_MS
        else -> START_LIMIT_MS
    }
    return if (noProgressMs >= limit) StallVerdict.RETRY else StallVerdict.KEEP_WAITING
}

/** Tras escuchar esto sin fallas, la canción vuelve a tener todos sus intentos. */
const val HEALTHY_PLAY_MS = 15_000L

fun shouldResetAttempts(listenedMs: Long): Boolean = listenedMs >= HEALTHY_PLAY_MS
