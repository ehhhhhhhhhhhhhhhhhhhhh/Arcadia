package com.bibliotecayt.data

/*
 * Vocabulario editable (parte pura, probada en la JVM): permite cambiar cómo se llaman las cosas en la app
 * ("lista" por "playlist", "Favoritas" por "Me gusta", "Biblioteca" por "Mi música"…).
 *
 * El cambio se hace al MOSTRAR el texto (nunca se tocan tus datos, ni los títulos de tus canciones o listas), en una sola
 * pasada: lo que escribís como nombre nuevo nunca se vuelve a reemplazar por otro cambio.
 */

/** Un nombre que se puede cambiar. [forms] = textos del idioma original (en minúscula) y si son plural. */
data class VocabTerm(val id: String, val label: String, val default: String, val defaultPlural: String, val forms: List<Pair<String, Boolean>>)

object VocabDefs {
    val ALL: List<VocabTerm> = listOf(
        VocabTerm("playlist", "Listas de reproducción", "lista", "listas",
            listOf("listas de reproducción" to true, "lista de reproducción" to false, "listas" to true, "lista" to false)),
        VocabTerm("favorites", "Favoritas", "Favoritas", "Favoritas", listOf("favoritas" to false)),
        VocabTerm("library", "Biblioteca", "Biblioteca", "Bibliotecas", listOf("bibliotecas" to true, "biblioteca" to false)),
        VocabTerm("queue", "Cola", "cola", "colas", listOf("colas" to true, "cola" to false)),
        VocabTerm("album", "Álbum", "álbum", "álbumes", listOf("álbumes" to true, "álbum" to false)),
        VocabTerm("artist", "Artista", "artista", "artistas", listOf("artistas" to true, "artista" to false)),
        VocabTerm("song", "Canción", "canción", "canciones", listOf("canciones" to true, "canción" to false)),
        VocabTerm("radio", "Radio", "radio", "radios", listOf("radios" to true, "radio" to false)),
        VocabTerm("download", "Descarga", "descarga", "descargas", listOf("descargas" to true, "descarga" to false)),
        VocabTerm("froom", "Arcadia Froom", "Arcadia Froom", "Arcadia Froom", listOf("arcadia froom" to false))
    )
    fun byId(id: String): VocabTerm? = ALL.firstOrNull { it.id == id }
}

/**
 * Plural simple del nombre elegido: "playlist" -> "playlists", "canción" -> "canciones", "luz" -> "luces", "color" -> "colores".
 * Termina en vocal o en consonante "extranjera" (t, k, p, b…) -> "s"; en l, r, n, d, j -> "es"; en s/x queda igual.
 * Si no acierta, se puede escribir el plural a mano.
 */
fun defaultPlural(singular: String): String {
    val s = singular.trim()
    if (s.isEmpty()) return s
    val last = s.last().lowercaseChar()
    return when {
        s.endsWith("ión", true) || s.endsWith("ón", true) -> s.dropLast(2) + "ones"
        last in "aeiouáéíóú" -> s + "s"
        last == 's' || last == 'x' -> s
        last == 'z' -> s.dropLast(1) + "ces"
        last in "lrndj" -> s + "es"
        else -> s + "s"
    }
}

/** "id=singular|plural" separados por saltos de línea. Ignora líneas rotas. */
fun parseVocab(raw: String): Map<String, Pair<String, String>> {
    val m = LinkedHashMap<String, Pair<String, String>>()
    for (line in raw.split('\n')) {
        val i = line.indexOf('=')
        if (i <= 0) continue
        val id = line.substring(0, i).trim()
        if (VocabDefs.byId(id) == null) continue
        val parts = line.substring(i + 1).split('|')
        val sing = parts.getOrNull(0)?.trim().orEmpty().take(30)
        if (sing.isEmpty()) continue
        val plur = parts.getOrNull(1)?.trim().orEmpty().take(30)
        m[id] = sing to plur
    }
    return m
}

fun encodeVocab(m: Map<String, Pair<String, String>>): String =
    m.entries.filter { VocabDefs.byId(it.key) != null && it.value.first.isNotBlank() }
        .joinToString("\n") { it.key + "=" + it.value.first.replace('\n', ' ').replace('|', ' ').trim() + "|" + it.value.second.replace('\n', ' ').replace('|', ' ').trim() }

/** Prepara el reemplazo una sola vez (se vuelve a armar solo cuando cambia el vocabulario). null = nada que cambiar. */
class VocabEngine(custom: Map<String, Pair<String, String>>) {
    private val map = HashMap<String, Pair<String, Boolean>>()   // texto original en minúscula -> (nombre nuevo, ¿es plural?)
    private val regex: Regex?

    init {
        for ((id, v) in custom) {
            val t = VocabDefs.byId(id) ?: continue
            val sing = v.first.trim()
            if (sing.isEmpty() || sing == t.default && (v.second.isBlank() || v.second.trim() == t.defaultPlural)) continue
            val plur = v.second.trim().ifEmpty { defaultPlural(sing) }
            for ((form, isPlural) in t.forms) map[form] = (if (isPlural) plur else sing) to isPlural
        }
        regex = if (map.isEmpty()) null else
            Regex("(?<![\\p{L}\\p{N}])(" + map.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    }

    val isEmpty: Boolean get() = regex == null

    fun apply(text: String): String {
        val r = regex ?: return text
        if (text.isEmpty()) return text
        return r.replace(text) { m ->
            val src = m.value
            val (rep, _) = map[src.lowercase()] ?: return@replace src
            matchCase(src, rep)
        }
    }

    private fun matchCase(src: String, rep: String): String = when {
        src.length > 1 && src.all { !it.isLetter() || it.isUpperCase() } -> rep.uppercase()
        src.first().isUpperCase() -> rep.replaceFirstChar { it.uppercaseChar() }
        // minúscula: solo se baja la primera letra si el resto ya está en minúscula (no se rompen nombres como "DJ Set")
        rep.drop(1).none { it.isUpperCase() } -> rep.replaceFirstChar { it.lowercaseChar() }
        else -> rep
    }
}
