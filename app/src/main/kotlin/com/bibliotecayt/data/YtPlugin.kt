package com.bibliotecayt.data

/*
 * Caché del reproductor de YouTube ya procesado (lógica pura, probada en JVM).
 *
 * POR QUÉ: yt-dlp 2026.12.x usa por defecto un cliente («tv_samsung») cuyo desafío de JavaScript se resuelve con QuickJS (sin JIT)
 * y hay que procesar de nuevo TODO el código del reproductor (~5 MB) en CADA ejecución: 10-16 s en un teléfono. yt-dlp trae esa caché
 * apagada (`_ENABLE_PREPROCESSED_PLAYER_CACHE = False`, sin opción de línea de comandos). Medido por otros proyectos con el mismo
 * yt-dlp y la caché activada: 17 s → 2,6 s; la resolución del desafío pasa de ~12 s a ~1 s.
 *
 * CÓMO: un plugin mínimo de yt-dlp (se escribe en la carpeta privada de la app y se pasa con --plugin-dirs) que prende esa bandera.
 * Si una versión futura de yt-dlp cambia ese detalle interno, el plugin no hace nada y todo sigue como antes (nunca rompe la extracción).
 */
const val PLUGIN_REL_PATH = "arcadia/yt_dlp_plugins/extractor/arcadia_ejs_cache.py"

val PLUGIN_SOURCE: String = """
# Arcadia: activa la caché del reproductor de YouTube ya procesado de yt-dlp (EJS). No hace nada si yt-dlp cambia ese detalle.
try:
    from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP
    if hasattr(EJSBaseJCP, '_ENABLE_PREPROCESSED_PLAYER_CACHE'):
        EJSBaseJCP._ENABLE_PREPROCESSED_PLAYER_CACHE = True
except Exception:
    pass
""".trimStart()

data class CacheFile(val name: String, val size: Long, val modifiedMs: Long)

private const val DAY_MS = 24L * 3600_000

/** ¿Ya hay un reproductor procesado guardado y reciente? Si no, conviene prepararlo al abrir la app (así la primera canción no lo paga). */
fun solverCacheWarm(files: List<CacheFile>, now: Long, maxAgeMs: Long = 2 * DAY_MS): Boolean =
    files.any { it.size > 100_000L && now - it.modifiedMs in 0..maxAgeMs }

/** Archivos de la caché que sobran: cada reproductor nuevo guarda ~5 MB y yt-dlp no los rota. Se conservan los 4 más nuevos y de menos de 7 días. */
fun solverCachePrune(files: List<CacheFile>, now: Long, maxFiles: Int = 4, maxAgeMs: Long = 7 * DAY_MS): List<String> {
    val keep = files.sortedByDescending { it.modifiedMs }.take(maxFiles).filter { now - it.modifiedMs <= maxAgeMs }.map { it.name }.toSet()
    return files.map { it.name }.filter { it !in keep }
}
