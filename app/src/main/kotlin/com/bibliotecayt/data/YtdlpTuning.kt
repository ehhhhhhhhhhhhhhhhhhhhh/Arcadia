package com.bibliotecayt.data

/*
 * Afinación de yt-dlp en Android (lógica pura, probada en JVM).
 *
 * yt-dlp solo activa «deno» por defecto; QuickJS (el motor que se puede empaquetar en Android) hay que pedirlo con
 * `--js-runtimes quickjs[:ruta]`. Si ningún motor de JavaScript queda activo, YouTube exige resolver el desafío «n» y la extracción
 * se arrastra o falla. Acá se decide qué motor pedir y se interpreta la medición que hace el diagnóstico dentro de la app.
 */

/** Nombres de archivo que identifican un QuickJS empaquetado (libqjs.so, libquickjs.so, qjs, quickjs…). */
fun looksLikeQuickJs(fileName: String): Boolean {
    val n = fileName.lowercase()
    if (n.endsWith(".js") || n.endsWith(".txt") || n.endsWith(".md") || n.endsWith(".zip")) return false
    return n == "qjs" || n == "quickjs" || n.contains("libqjs") || n.contains("libquickjs") || n.contains("quickjs")
}

/** Argumento `--js-runtimes` a pasar: `quickjs:<ruta>` con el primer candidato (orden estable), o null si no hay ninguno. */
fun pickJsRuntimeArg(dir: String, files: List<String>): String? {
    val best = files.filter { looksLikeQuickJs(it) }.sortedWith(compareBy({ !it.lowercase().startsWith("lib") }, { it.length }, { it })).firstOrNull() ?: return null
    return "quickjs:" + dir.trimEnd('/') + "/" + best
}

/** Líneas del encabezado `-v` de yt-dlp que importan: versión, Python y motores de JavaScript detectados. */
fun verboseHighlights(verbose: String): List<String> =
    verbose.lineSequence().map { it.trim() }.filter { l ->
        val x = l.lowercase()
        "yt-dlp version" in x || x.startsWith("[debug] python") || "js runtimes" in x || "javascript runtime" in x ||
            "yt-dlp-ejs" in x || "ejs" in x && "[debug]" in x || "no supported javascript" in x || "remote components" in x ||
            "lazy" in x && "extractors" in x
    }.take(10).toList()

/** ¿El encabezado dice que hay un motor de JavaScript activo? null = no se pudo saber. */
fun jsRuntimeDetected(verbose: String): Boolean? {
    val x = verbose.lowercase()
    if ("no supported javascript runtime" in x) return false
    val line = x.lineSequence().firstOrNull { "js runtimes" in it } ?: return null
    return !(line.contains("none") || line.trim().endsWith(":") || line.contains("[]"))
}

/** Una medición del diagnóstico: cuánto tardó y si terminó bien. */
data class YtStep(val label: String, val ms: Long, val ok: Boolean, val note: String = "")

/**
 * Interpreta las mediciones y dice DÓNDE se va el tiempo.
 * [start] = arrancar yt-dlp sin hacer nada (`--version`), [full] = extracción normal, [noJs] = extracción con un cliente que no necesita JavaScript.
 */
fun diagnoseYtdlp(start: YtStep, full: YtStep, noJs: YtStep?, jsRuntime: Boolean?): List<String> {
    val out = ArrayList<String>()
    if (start.ms > 6_000) out += "Arrancar yt-dlp tarda ${start.ms / 1000} s solo en iniciar Python y cargar el programa: el teléfono es lento para esto (CPU/almacenamiento o poca memoria libre)."
    else out += "Arrancar yt-dlp tarda ${start.ms} ms: el inicio no es el problema."
    if (!full.ok) out += "La extracción normal falló (${full.note.take(80)})."
    else {
        val extra = full.ms - start.ms
        out += "Extraer una canción tarda ${full.ms / 1000} s en total (≈${extra.coerceAtLeast(0) / 1000} s sin contar el arranque)."
    }
    if (noJs != null && noJs.ok && full.ok) {
        val saved = full.ms - noJs.ms
        out += if (saved > 8_000) "Con un cliente que no usa JavaScript tarda ${noJs.ms / 1000} s (ahorra ${saved / 1000} s): el desafío de JavaScript es lo que más pesa."
               else "Con un cliente que no usa JavaScript tarda ${noJs.ms / 1000} s: el JavaScript no explica la demora."
    } else if (noJs != null && !noJs.ok) out += "El cliente sin JavaScript falló (${noJs.note.take(60)}): no sirve como atajo en este momento."
    when (jsRuntime) {
        false -> out += "yt-dlp NO encontró ningún motor de JavaScript: YouTube exige resolver un desafío y sin motor la extracción se arrastra o falla."
        true -> out += "yt-dlp detectó un motor de JavaScript."
        null -> out += "No se pudo leer qué motor de JavaScript detectó yt-dlp."
    }
    return out
}

/**
 * Cuando el usuario salta a una canción cuyo enlace ya se está preparando en segundo plano, conviene ESPERAR a ese lote en lugar de
 * cortarlo y empezar de cero (se perderían los segundos ya invertidos). Espera mientras siga en curso y no pase [maxMs].
 */
fun shouldAwaitWarm(inFlight: Set<String>, id: String, waitedMs: Long, maxMs: Long = 70_000L): Boolean = id in inFlight && waitedMs < maxMs

/** Cola de precarga de enlaces: la canción más cercana primero, sin repetir ni incluir las que ya tienen enlace vigente. */
fun warmOrder(ahead: List<String>, hasUrl: (String) -> Boolean): List<String> = ahead.distinct().filterNot(hasUrl)
