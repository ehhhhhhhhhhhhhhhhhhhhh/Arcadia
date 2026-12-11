package com.bibliotecayt.data

import java.io.File
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest

/**
 * Validaciones de seguridad (parte pura, sin Android):
 * enlaces, nombres de archivo, rutas, argumentos de procesos externos y huellas SHA-256.
 *
 * Regla de oro: lo que escribe el usuario o llega de internet NUNCA se concatena en un comando.
 * Los procesos externos (yt-dlp, FFmpeg) reciben argumentos separados y las URLs deben empezar con https://.
 */
object Security {
    private val videoIdRe = Regex("^[A-Za-z0-9_-]{11}$")
    private val reserved = setOf("con", "prn", "aux", "nul", "com1", "com2", "com3", "com4", "lpt1", "lpt2", "lpt3")

    fun isVideoId(s: String?): Boolean = s != null && videoIdRe.matches(s)

    fun isHttps(url: String): Boolean = url.startsWith("https://", ignoreCase = true) && clean(url) != null

    /**
     * Devuelve el enlace limpio si es seguro de pasar a un proceso externo, o null:
     * solo http/https, con host, sin espacios ni caracteres de control, sin usuario:clave y de largo razonable.
     * Los http se llevan a https.
     */
    fun cleanUrl(raw: String?): String? {
        val u = clean(raw ?: return null) ?: return null
        return if (u.startsWith("http://", true)) "https://" + u.substring(7) else u
    }

    private fun clean(raw: String): String? {
        val u = raw.trim()
        if (u.isEmpty() || u.length > 2048) return null
        if (u.any { it.isWhitespace() || it.code < 32 || it.code == 127 }) return null
        if (!(u.startsWith("https://", true) || u.startsWith("http://", true))) return null
        val uri = runCatching { URI(u) }.getOrNull() ?: return null
        if (uri.host.isNullOrBlank() || uri.userInfo != null) return null
        return u
    }

    /** Nombre de archivo o carpeta seguro: sin separadores, caracteres raros, puntos finales ni nombres reservados. */
    fun fileName(s: String, fallback: String = "Desconocido", max: Int = 80): String {
        var t = s.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f\\u007f]"), "")
            .replace(Regex("\\s+"), " ").trim()
        t = t.trimStart('.', ' ').trimEnd('.', ' ')
        if (t.take(max).lowercase() in reserved) t = "_$t"
        t = t.take(max).trimEnd('.', ' ')
        return t.ifBlank { fallback }
    }

    /** ¿[file] está realmente dentro de [root]? (resuelve ".." y enlaces simbólicos) */
    fun isInside(root: File, file: File): Boolean = runCatching {
        val r = root.canonicalFile.path
        val f = file.canonicalFile.path
        f == r || f.startsWith(r + File.separator)
    }.getOrDefault(false)

    /** Un valor que va como argumento posicional no puede empezar con "-" (se confundiría con una opción). */
    fun isSafePositional(s: String): Boolean = s.isNotEmpty() && !s.startsWith("-") && s.none { it.code < 32 }

    // ---------- huellas ----------
    fun sha256(file: File): String = file.inputStream().use { sha256(it) }

    fun sha256(inp: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = inp.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Lee un archivo SHA2-256SUMS ("<hash>  <nombre>") y devuelve nombre -> hash. Ignora líneas inválidas. */
    fun parseSums(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (line in text.lines()) {
            val m = Regex("^([0-9a-fA-F]{64})\\s+\\*?(\\S+)\\s*$").find(line.trim()) ?: continue
            out[m.groupValues[2]] = m.groupValues[1].lowercase()
        }
        return out
    }

    fun sameHash(a: String, b: String): Boolean {
        val x = a.trim().lowercase()
        val y = b.trim().lowercase()
        if (x.length != y.length || x.isEmpty()) return false
        var r = 0
        for (i in x.indices) r = r or (x[i].code xor y[i].code)     // comparación de tiempo constante
        return r == 0
    }

    /** Versiones de yt-dlp tipo 2025.10.22 (o 2025.10.22.1). Devuelve algo comparable o null. */
    fun ytdlpVersion(v: String?): List<Int>? {
        val m = Regex("^(\\d{4})\\.(\\d{2})\\.(\\d{2})(?:\\.(\\d+))?").find(v?.trim() ?: return null) ?: return null
        return m.groupValues.drop(1).map { it.toIntOrNull() ?: 0 }
    }

    fun versionCompare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }
}
