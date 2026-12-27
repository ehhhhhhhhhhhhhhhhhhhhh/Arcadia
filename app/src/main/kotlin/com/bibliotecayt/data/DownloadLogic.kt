package com.bibliotecayt.data

import kotlin.math.max
import kotlin.math.min

/*
 * Reglas de las descargas (parte pura, probada en la JVM): cuándo un archivo terminado está bien,
 * qué errores vale la pena reintentar y cuánto esperar entre intentos.
 */

data class Validation(val ok: Boolean, val reason: String = "")

/**
 * Revisa un archivo terminado. [actualSec] = duración que se pudo leer del archivo (null si no se pudo leer),
 * [expectedSec] = duración esperada según el catálogo (0 si no se sabe).
 * Se rechaza lo vacío, lo ilegible y lo que quedó cortado; lo que no se puede comprobar (sin duración esperada) se acepta.
 */
fun validateDownload(sizeBytes: Long, actualSec: Double?, expectedSec: Long, minBytes: Long = 8_000): Validation {
    if (sizeBytes < minBytes) return Validation(false, "El archivo quedó vacío o incompleto")
    if (actualSec == null) {
        // no se pudo leer la duración: con un tamaño razonable se da por bueno (puede ser un formato que el celular no analiza)
        return if (sizeBytes >= 50_000) Validation(true) else Validation(false, "No se pudo leer el archivo")
    }
    if (actualSec < 1.0) return Validation(false, "El archivo no tiene audio")
    if (expectedSec > 0) {
        val low = expectedSec - max(5.0, expectedSec * 0.12)
        val high = expectedSec + max(30.0, expectedSec * 0.5)
        if (actualSec < low) return Validation(false, "Quedó cortado: dura ${actualSec.toInt()} s y se esperaban ${expectedSec} s")
        if (actualSec > high) return Validation(false, "Dura ${actualSec.toInt()} s y se esperaban ${expectedSec} s: puede ser otro video")
    }
    return Validation(true)
}

private val PERMANENT = listOf(
    "video unavailable", "private video", "sign in", "age-restricted", "age restricted", "confirm your age", "copyright",
    "members-only", "members only", "not available in your country", "blocked it", "has been removed", "no longer available",
    "this video is not available", "premium", "el enlace no es válido", "solo wifi", "modo de consumo", "no hay espacio",
    "no space left", "permission denied", "la carpeta elegida", "no se pudo crear"
)

/** ¿Vale la pena reintentar? No si el error es definitivo (video privado, borrado, bloqueado, sin espacio…); sí si parece de red o de un archivo mal bajado. */
fun isRetryable(message: String?): Boolean {
    val m = (message ?: return true).lowercase()
    return PERMANENT.none { m.contains(it) }
}

const val MAX_DL_ATTEMPTS = 3

/** Espera antes del intento siguiente: progresiva (5 s, 15 s, 45 s… máximo 60 s) o corta y fija (1 s). [attempt] = el intento que acaba de fallar (1, 2…). */
fun backoffMs(attempt: Int, progressive: Boolean): Long {
    if (!progressive) return 1_000L
    var ms = 5_000L
    repeat((attempt - 1).coerceAtLeast(0)) { ms *= 3 }
    return min(60_000L, ms)
}


/** Resumen corto y legible del motivo por el que falló una descarga (la última línea útil de yt-dlp, sin «ERROR:» ni el id). */
fun downloadErrorSummary(message: String?): String {
    val line = (message ?: "").lines().map { it.trim() }.lastOrNull { it.isNotEmpty() } ?: return "motivo desconocido"
    var t = line.removePrefix("ERROR:").trim().replace(Regex("^\\[[^\\]]+\\]\\s*[A-Za-z0-9_-]{11}:\\s*"), "")
    if (t.isEmpty()) t = line
    return if (t.length > 90) t.take(87) + "…" else t
}

/**
 * ¿Esta descarga usa la vía rápida (audio original directo, sin yt-dlp ni ffmpeg)? Solo para audio en su formato original (M4A):
 * MP3 y Opus necesitan convertir y los videos necesitan unir pistas, y eso solo lo hace el método completo.
 */
fun useFastDownload(enabled: Boolean, isVideo: Boolean, audioFormat: String, validVideoId: Boolean): Boolean =
    enabled && !isVideo && audioFormat == "m4a" && validVideoId
