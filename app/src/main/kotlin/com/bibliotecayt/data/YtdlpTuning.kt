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
 * [start] = arrancar yt-dlp sin hacer nada (`--version`), [full] = extracción normal, [probes] = una extracción por cliente de YouTube.
 * Una ejecución completa que ya terminó (aunque haya fallado al elegir formato) sirve de medida del arranque «en caliente».
 */
/** La línea que explica el error de yt-dlp (la que empieza con «ERROR:»), sin el volcado de depuración. */
fun shortYtError(raw: String): String {
    val line = raw.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("ERROR:") } ?: raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: raw
    return line.removePrefix("ERROR:").trim().replace(Regex("^\\[youtube\\] [\\w-]{11}: "), "").take(140)
}

fun diagnoseYtdlp(start: YtStep, full: YtStep, probes: List<ClientProbe>, picked: String?, jsRuntime: Boolean?): List<String> {
    val out = ArrayList<String>()
    val warm = probes.filter { it.ms > 0 }.minOfOrNull { it.ms }
    if (warm != null && start.ms > 6_000 && warm < start.ms / 2)
        out += "El primer arranque tardó ${start.ms / 1000} s pero las ejecuciones siguientes tardaron ${warm / 1000} s: es la carga en frío (Android sacó los archivos de yt-dlp de la memoria), no el programa en sí."
    else if (start.ms > 6_000) out += "Arrancar yt-dlp tarda ${start.ms / 1000} s solo en iniciar Python y cargar el programa: el teléfono es lento para esto (CPU, almacenamiento o poca memoria libre)."
    else out += "Arrancar yt-dlp tarda ${start.ms} ms: el inicio no es el problema."
    if (!full.ok) out += if (looksLikeBotWall(full.note))
        "La extracción normal NO falló por lentitud: YouTube pidió verificación («no soy un bot») para tu conexión. Eso depende de la red y del momento, no de la potencia del teléfono; la app prueba otros clientes por su cuenta."
        else "La extracción normal falló (${full.note.take(80)})."
    else {
        out += "Extraer una canción con el método normal tarda ${full.ms / 1000} s."
        if (warm != null && full.ms - warm > 8_000)
            out += "De esos, unos ${(full.ms - warm) / 1000} s son del método normal de YouTube (desafío de JavaScript y varios clientes web): es lo que más pesa."
    }
    for (p in probes) out += "Cliente ${p.client}: ${if (p.ok) "sirve, ${p.ms / 1000.0} s" else "no sirvió (${p.note.take(50)})"}".replace(".0 s", " s")
    out += if (picked != null) {
        val ms = probes.firstOrNull { it.client == picked }?.ms ?: 0L
        "Cliente elegido: $picked (${ms / 1000} s). Se usa desde ahora; si falla 3 veces seguidas se vuelve al método normal."
    } else "Ningún cliente fue claramente más rápido que el normal (o no se pudo validar su audio): se mantiene el método normal."
    when (jsRuntime) {
        false -> out += "yt-dlp NO encontró ningún motor de JavaScript: sin motor, YouTube exige un desafío que no se puede resolver."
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
