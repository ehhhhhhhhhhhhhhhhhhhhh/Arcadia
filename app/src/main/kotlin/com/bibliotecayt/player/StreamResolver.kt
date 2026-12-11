package com.bibliotecayt.player

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.bibliotecayt.App
import com.bibliotecayt.data.InnerTube
import com.bibliotecayt.data.NetBlocked
import com.bibliotecayt.data.NetFeature
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.Security
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Convierte "ytstream:<id>" en la URL real de audio justo cuando hace falta.
 * 1) InnerTube (HTTP directo, ~0,5 s)  2) yt-dlp (lento) si falla o si la URL anterior no sirvió.
 */
@OptIn(UnstableApi::class)
object StreamResolver : ResolvingDataSource.Resolver {
    private val cache = ConcurrentHashMap<String, Pair<String, Long>>()
    private val locks = ConcurrentHashMap<String, Any>()
    private val ytDlpOnly = ConcurrentHashMap.newKeySet<String>()

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        if (dataSpec.uri.scheme != "ytstream") return dataSpec
        return dataSpec.withUri(Uri.parse(urlFor(dataSpec.uri.schemeSpecificPart.trim('/'))))
    }

    /** La URL guardada falló (venció o está atada a otra red): se descarta; en el reintento se usa otra vía. */
    fun invalidate(id: String, useYtDlp: Boolean) {
        cache.keys.removeAll { it.substringBefore('#') == id }
        if (useYtDlp) ytDlpOnly.add(id)
    }

    /**
     * Resuelve la URL en segundo plano, sin bloquear a nadie: cuando el reproductor la pide ya está lista (o espera a esta misma
     * resolución en vez de repetirla). Solo usa la vía rápida (InnerTube): si falla no se lanza yt-dlp (lento y pesado) a ciegas,
     * y no pasa nada: se resuelve normal al reproducir.
     */
    fun warm(id: String) {
        if (!Security.isVideoId(id)) return
        App.scope.launch {
            runCatching {
                val q = NetPolicy.streamQuality()
                val hit = cache["$id#$q"]
                if (hit == null || hit.second <= System.currentTimeMillis() + 120_000) urlFor(id, fallbackYtDlp = false)
            }
        }
    }

    /** Quita las URL vencidas (el mapa no debe crecer sin límite si se precalientan muchos resultados de búsqueda). */
    private fun prune() {
        if (cache.size < 120) return
        val now = System.currentTimeMillis()
        cache.entries.removeAll { it.value.second <= now }
    }

    /** La URL guardada es de una calidad concreta: si cambia la calidad (por ejemplo, pasás de Wi-Fi a datos), se pide otra. */
    fun urlFor(id: String, fallbackYtDlp: Boolean = true): String = synchronized(locks.getOrPut(id) { Any() }) {
        NetPolicy.check(NetFeature.STREAM)
        val q = NetPolicy.streamQuality()
        val key = "$id#$q"
        val hit = cache[key]
        if (hit != null && hit.second > System.currentTimeMillis() + 120_000) hit.first
        else resolve(id, q, fallbackYtDlp).also { prune(); cache[key] = it }.first
    }

    private fun resolve(id: String, q: String, fallbackYtDlp: Boolean): Pair<String, Long> {
        if (!Security.isVideoId(id)) throw IOException("Identificador de video inválido")
        if (fallbackYtDlp && ytDlpOnly.remove(id)) return viaYtDlp(id, q)
        return try { InnerTube.audioUrl(id, q) }
        catch (e: NetBlocked) { throw e }
        catch (e: Exception) { if (fallbackYtDlp) viaYtDlp(id, q) else throw e }
    }

    private fun viaYtDlp(id: String, quality: String): Pair<String, Long> {
        try {
            runBlocking { App.engine.await() }
            fun run(fast: Boolean): String {
                val req = YoutubeDLRequest("https://www.youtube.com/watch?v=$id")
                req.addOption("--no-playlist")
                req.addOption("--no-warnings")
                req.addOption("--socket-timeout", "10")
                // cliente liviano de YouTube: evita bajar la página completa y resuelve bastante más rápido
                if (fast) req.addOption("--extractor-args", "youtube:player_client=android_vr")
                req.addOption("-f", when (quality) {
                    "low" -> "worstaudio[ext=m4a]/worstaudio"
                    "normal" -> "bestaudio[abr<=130][ext=m4a]/bestaudio[abr<=130]/bestaudio[ext=m4a]/bestaudio"
                    else -> "bestaudio[ext=m4a]/bestaudio"
                })
                req.addOption("-g")
                return YoutubeDL.getInstance().execute(req).out
            }
            val out = try { run(true) } catch (e: Exception) { run(false) }
            val url = out.lines().map { it.trim() }.firstOrNull { it.startsWith("http") }
                ?: throw IOException("No se obtuvo la URL de audio")
            return url to System.currentTimeMillis() + 4 * 3600_000L
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException(e.message ?: "Error al resolver el audio", e)
        }
    }
}
