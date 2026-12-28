package com.bibliotecayt.data

/** Una descarga candidata a limpiar: su tamaño y cuándo fue la última vez que se usó (escucharla o, si nunca sonó, bajarla). */
class StaleCand(val videoId: String, val sizeBytes: Long, val lastUsedAt: Long)

const val STALE_DAYS = 180
private const val DAY_MS = 24L * 60 * 60 * 1000

/**
 * «Limpieza inteligente»: descargas que no se usan hace [minDays] días o más, de la más pesada a la más liviana.
 * Los [protectedIds] (favoritas) nunca se sugieren.
 */
fun staleDownloads(cands: List<StaleCand>, nowMs: Long, minDays: Int = STALE_DAYS, protectedIds: Set<String> = emptySet()): List<StaleCand> =
    cands.filter { it.videoId !in protectedIds && nowMs - it.lastUsedAt >= minDays * DAY_MS }
        .sortedWith(compareByDescending<StaleCand> { it.sizeBytes }.thenBy { it.lastUsedAt })

/** Último uso: el más reciente entre la última reproducción (si hubo) y el momento de la descarga. */
fun lastUsedAt(addedAt: Long, lastPlayedAt: Long?): Long = maxOf(addedAt, lastPlayedAt ?: 0L)
