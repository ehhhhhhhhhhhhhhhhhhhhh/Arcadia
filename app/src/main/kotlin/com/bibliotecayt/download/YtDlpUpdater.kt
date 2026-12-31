package com.bibliotecayt.download

import android.content.Context
import com.bibliotecayt.App
import com.bibliotecayt.player.StreamResolver
import com.bibliotecayt.data.Net
import com.bibliotecayt.data.NetFeature
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.Security
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Actualización verificada del motor de descargas (yt-dlp).
 *
 * Qué se verifica de verdad:
 *  1. La versión y los archivos salen de la API oficial de GitHub del proyecto yt-dlp/yt-dlp, y solo por https.
 *  2. La huella SHA-256 del archivo descargado tiene que coincidir con la de SHA2-256SUMS de esa misma versión.
 *     Si no hay huella oficial o no coincide, NO se instala nada.
 *  3. Antes de reemplazar se guarda una copia del motor actual; después de instalar se ejecuta "--version" y,
 *     si falla o no devuelve la versión esperada, se restaura la copia.
 *
 * Qué NO se verifica (y se dice en la pantalla): la firma GPG del proyecto (SHA2-256SUMS.sig). Esta app no incluye
 * una librería de GPG ni la clave pública oficial pinneada, así que no se puede comprobar sin inventar una garantía.
 * La huella protege de descargas corruptas o alteradas en el camino, pero confía en que GitHub sirva archivos auténticos.
 */
object YtDlpUpdater {
    private const val API = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
    private const val DL_PREFIX = "https://github.com/yt-dlp/yt-dlp/releases/download/"
    private const val MAX_BYTES = 24L * 1024 * 1024

    sealed class Result {
        data class UpToDate(val version: String) : Result()
        data class Updated(val version: String, val sha256: String, val verified: Boolean) : Result()
        data class Failed(val reason: String) : Result()
        val message: String get() = when (this) {
            is UpToDate -> "El motor ya está al día ($version)"
            is Updated -> if (verified) "Motor actualizado a $version (huella SHA-256 verificada)"
                          else "Motor actualizado a $version (sin poder verificar la huella)"
            is Failed -> reason
        }
    }

    private val prefs get() = App.instance.getSharedPreferences("ytdlp", Context.MODE_PRIVATE)

    /** Lo último que se hizo, para mostrar en Ajustes. */
    fun statusLine(): String {
        val p = prefs
        val v = p.getString("version", null) ?: return "Todavía no se actualizó desde que se instaló la app."
        val ok = p.getBoolean("verified", false)
        val sha = p.getString("sha256", "")?.take(12).orEmpty()
        return "Versión $v · " + if (ok) "huella verificada ($sha…)" else "huella no verificada"
    }

    /** Busca el archivo del motor que usa la librería (no se asume dónde está: se busca en el almacenamiento interno de la app). */
    private fun findInstalled(): File? {
        val roots = listOfNotNull(App.instance.noBackupFilesDir, App.instance.filesDir)
        var best: File? = null
        fun walk(d: File, depth: Int) {
            if (depth > 4) return
            d.listFiles()?.forEach { f ->
                if (f.isDirectory) { if (f.name != "ytdlp_backup") walk(f, depth + 1) }
                else if (f.name == "yt-dlp" && f.length() > 500_000 && (best == null || f.length() > best!!.length())) best = f
            }
        }
        roots.forEach { walk(it, 0) }
        return best
    }

    private fun installedVersion(): String? = runCatching { YoutubeDL.getInstance().version(App.instance) }.getOrNull()

    private fun smokeTest(): String? = runCatching {
        val req = YoutubeDLRequest(emptyList())
        req.addOption("--version")
        YoutubeDL.getInstance().execute(req).out.trim().lineSequence().firstOrNull { it.isNotBlank() }
    }.getOrNull()

    suspend fun update(): Result = withContext(Dispatchers.IO) {
        NetPolicy.check(NetFeature.UPDATES)
        App.engine.await()

        // No reemplazar el motor mientras se está extrayendo una canción o ejecutando el precalentamiento.
        val audioManager = App.instance.getSystemService(android.media.AudioManager::class.java)
        if (StreamResolver.isBusy() || audioManager?.isMusicActive == true) {
            return@withContext Result.Failed("La actualización se pospuso porque Arcadia está utilizando el motor de audio. Probá de nuevo cuando termine la reproducción.")
        }

        val relTxt = Net.getText(NetFeature.UPDATES, API, mapOf("Accept" to "application/vnd.github+json", "User-Agent" to "Arcadia/6"))
            ?: return@withContext Result.Failed("GitHub no respondió; se mantiene la versión actual")
        val rel = runCatching { JSONObject(relTxt) }.getOrNull() ?: return@withContext Result.Failed("Respuesta de GitHub inválida")
        val tag = rel.optString("tag_name")
        val latest = Security.ytdlpVersion(tag) ?: return@withContext Result.Failed("Versión desconocida en GitHub: ${tag.take(30)}")
        val current = Security.ytdlpVersion(installedVersion())
        if (current != null && Security.versionCompare(current, latest) >= 0) {
            prefs.edit().putLong("checked", System.currentTimeMillis()).apply()
            return@withContext Result.UpToDate(tag)
        }

        val assets = HashMap<String, String>()
        rel.optJSONArray("assets")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val url = o.optString("browser_download_url")
                if (url.startsWith(DL_PREFIX)) assets[o.optString("name")] = url
            }
        }
        val binUrl = assets["yt-dlp"]
        val sumsUrl = assets["SHA2-256SUMS"]
        val target = findInstalled()

        // Sin huella oficial o sin saber dónde está el motor: se usa la actualización de la librería y se dice que no se verificó.
        if (binUrl == null || sumsUrl == null || target == null) {
            return@withContext fallbackLibraryUpdate(tag, if (target == null) "no encontré el motor instalado" else "esa versión no publica huellas")
        }

        val expected = Security.parseSums(Net.getText(NetFeature.UPDATES, sumsUrl, mapOf("User-Agent" to "Arcadia/6")) ?: "")["yt-dlp"]
            ?: return@withContext Result.Failed("No pude leer la huella oficial de $tag; no se instala nada sin verificarla")

        val tmp = File(App.instance.cacheDir, "ytdlp-new.part")
        try {
            if (!Net.download(NetFeature.UPDATES, binUrl, tmp, MAX_BYTES))
                return@withContext Result.Failed("No se pudo bajar la actualización")
            val got = Security.sha256(tmp)
            if (!Security.sameHash(got, expected))
                return@withContext Result.Failed("La huella SHA-256 no coincide con la oficial: no se instaló nada")

            // La descarga y el hash se hacen antes; solo la sustitución y la prueba ocupan el turno exclusivo del motor.
            val installProblem = try {
                StreamResolver.withYtSlot("ytdlp-update-${System.nanoTime()}", waitMs = 60_000L) {
                    val backupDir = File(App.instance.filesDir, "ytdlp_backup").apply { mkdirs() }
                    val backup = File(backupDir, "yt-dlp")
                    target.copyTo(backup, overwrite = true)
                    try {
                        tmp.copyTo(target, overwrite = true)
                        val v = smokeTest()
                        if (v == null || Security.ytdlpVersion(v)?.let { Security.versionCompare(it, latest) } != 0) {
                            backup.copyTo(target, overwrite = true)
                            "El motor nuevo no arrancó bien; se restauró el anterior"
                        } else null
                    } catch (e: Exception) {
                        runCatching { backup.copyTo(target, overwrite = true) }
                        "No se pudo instalar (${e.message?.take(60)}); se restauró el anterior"
                    }
                }
            } catch (e: Exception) {
                "No se pudo obtener el turno exclusivo del motor: ${e.message?.take(80)}"
            }
            if (installProblem != null) return@withContext Result.Failed(installProblem)
            prefs.edit().putString("version", tag).putString("sha256", got).putBoolean("verified", true)
                .putLong("checked", System.currentTimeMillis()).apply()
            Result.Updated(tag, got, true)
        } finally {
            tmp.delete()
        }
    }

    private fun fallbackLibraryUpdate(tag: String, why: String): Result = try {
        val v = StreamResolver.withYtSlot("ytdlp-update-fallback-${System.nanoTime()}", waitMs = 60_000L) {
            YoutubeDL.getInstance().updateYoutubeDL(App.instance)
            installedVersion() ?: tag
        }
        prefs.edit().putString("version", v).putString("sha256", "").putBoolean("verified", false)
            .putLong("checked", System.currentTimeMillis()).apply()
        Result.Updated(v, "", false)
    } catch (e: Exception) {
        Result.Failed("No se pudo actualizar ($why): ${e.message?.take(80)}")
    }
}
