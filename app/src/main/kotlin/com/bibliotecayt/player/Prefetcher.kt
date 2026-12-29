package com.bibliotecayt.player

import android.net.Uri
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheWriter
import com.bibliotecayt.App
import com.bibliotecayt.data.EngineMode
import com.bibliotecayt.data.Net
import com.bibliotecayt.data.NetFeature
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.PrefetchBook
import com.bibliotecayt.data.PrefetchEnv
import com.bibliotecayt.data.PrefetchPhase
import com.bibliotecayt.data.Security
import com.bibliotecayt.data.fullPrefetchAllowed
import com.bibliotecayt.data.headBytes
import com.bibliotecayt.data.headPrefetchAllowed
import com.bibliotecayt.data.headReady
import com.bibliotecayt.data.playMetrics
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Precarga de la canción SIGUIENTE (prioridad 5 de 6: la canción actual y su recuperación mandan siempre).
 *
 *  - Inteligente: guarda la cabecera (~25 s, configurable) para que arranque al instante. NO es un límite: al sonar, el propio
 *    reproductor sigue pidiendo y guardando el resto en la misma caché (mismo CacheDataSource y misma clave) con su buffer grande.
 *  - Canción completa: guarda toda la canción de la siguiente, si hay datos, batería y espacio; si falla, igual se reproduce por streaming.
 *
 * Reglas: un solo trabajo a la vez; nunca lanza yt-dlp (la URL sale de la caché del resolvedor o de una vía rápida); se cancela cuando esa
 * canción pasa a ser la actual (para no tener dos escritores sobre el mismo recurso), cuando cambia la cola o cuando el reproductor se
 * queda sin buffer; no se da por completa una canción sin comprobar que lo guardado cubre su largo real.
 */
@OptIn(UnstableApi::class)
object Prefetcher {
    private val book = PrefetchBook()
    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "prefetch").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }

    private class Job(val id: String, val full: Boolean, val seconds: Int) {
        @Volatile var writer: CacheWriter? = null
        @Volatile var cancelled = false
        @Volatile var future: Future<*>? = null
    }
    @Volatile private var current: Job? = null
    @Volatile var yielded: Boolean = false; private set   // se cortó para dejarle la red a la canción actual: hay que reanudar cuando se estabilice

    fun phase(id: String): PrefetchPhase = book.phase(id)

    private fun env(): PrefetchEnv {
        val app = App.instance
        val free = runCatching { StatFs(app.cacheDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        val power = runCatching { app.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true }.getOrDefault(false)
        return PrefetchEnv(
            enabled = App.settings.prefetch,
            modeAllows = NetPolicy.allowed(NetFeature.PREFETCH) && NetPolicy.allowed(NetFeature.STREAM),
            metered = Net.isMetered(), wifiOnly = App.settings.prefetchWifiOnly, powerSave = power,
            freeBytes = free, cacheLimitBytes = App.settings.cacheMb * 1024L * 1024L, cacheUsedBytes = MediaCache.usedBytes()
        )
    }

    /** Pide precargar [id]. Reemplaza cualquier otro trabajo (solo hay una «siguiente»). */
    fun request(id: String, full: Boolean, seconds: Int) {
        if (!Security.isVideoId(id)) return
        val e = env()
        val wantFull = full && fullPrefetchAllowed(e)
        if (!headPrefetchAllowed(e)) return
        synchronized(this) {
            val cur = current
            if (cur != null && cur.id == id && !cur.cancelled && (cur.full || !wantFull)) return      // ya está en curso
            if (!book.canStart(id, wantFull, System.currentTimeMillis())) return
            if (cur != null) stop(cur)
            yielded = false
            val job = Job(id, wantFull, seconds)
            current = job
            book.set(id, PrefetchPhase.RESOLVING)
            job.future = exec.submit { run(job) }
        }
    }

    /** La canción actual necesita la red o cambió la cola: se corta lo que esté bajando (lo ya guardado se conserva). */
    fun cancelAll(yieldToPlayback: Boolean = false) {
        synchronized(this) {
            current?.let { stop(it); playMetrics.jobCancelled() }
            if (yieldToPlayback) yielded = true
        }
    }

    /** Esa canción pasó a ser la actual: el reproductor sigue por su cuenta desde lo guardado (un solo escritor sobre el recurso). */
    fun onBecameCurrent(id: String) {
        synchronized(this) { current?.takeIf { it.id == id }?.let { stop(it); playMetrics.jobCancelled() } }
    }

    private fun stop(j: Job) {
        j.cancelled = true
        runCatching { j.writer?.cancel() }
        runCatching { j.future?.cancel(true) }
    }

    private fun run(job: Job) {
        val id = job.id
        val t0 = SystemClock.elapsedRealtime()
        try {
            if (job.cancelled) { book.set(id, PrefetchPhase.CANCELED); return }
            // la URL sale de la caché del resolvedor (la dejó warmAhead); en «Only YouTube-DLP» jamás se lanza yt-dlp desde aquí
            var url = StreamResolver.peekUrl(id)
            if (url == null && EngineMode.of(App.settings.engine) != EngineMode.YTDLP)
                url = runCatching { StreamResolver.fastOnly { StreamResolver.urlFor(id, false) } }.getOrNull()
            if (url == null) { book.set(id, PrefetchPhase.IDLE); playMetrics.prefetchState("esperando la URL de $id"); return }   // se reintenta cuando llegue
            if (job.cancelled) { book.set(id, PrefetchPhase.CANCELED); return }
            val want = headBytes(job.seconds)
            val st0 = MediaCache.state(id)
            if (!job.full && headReady(st0.cachedFromStart, want, st0.contentLength)) { book.set(id, PrefetchPhase.DONE_HEAD); return }
            if (job.full && st0.complete) { book.set(id, PrefetchPhase.DONE_FULL); return }
            book.set(id, if (job.full) PrefetchPhase.FULL else PrefetchPhase.HEAD)
            val spec = DataSpec.Builder().setUri(Uri.parse("ytstream:$id")).setPosition(0L)
                .setLength(if (job.full) C.LENGTH_UNSET.toLong() else want).build()
            val writer = CacheWriter(MediaCache.streamFactory("prefetch").createDataSource(), spec, null, null)
            job.writer = writer
            writer.cache()
            if (job.cancelled) { book.set(id, PrefetchPhase.CANCELED); return }
            val st = MediaCache.state(id)
            val ok = if (job.full) st.complete else headReady(st.cachedFromStart, want, st.contentLength)
            if (ok) { book.set(id, if (job.full) PrefetchPhase.DONE_FULL else PrefetchPhase.DONE_HEAD); playMetrics.prefetched(id, SystemClock.elapsedRealtime() - t0) }
            else book.failed(id, System.currentTimeMillis())            // quedó incompleta: no se da por lista
        } catch (e: Throwable) {
            if (job.cancelled || e is InterruptedException || e is java.io.InterruptedIOException) { book.set(id, PrefetchPhase.CANCELED) }
            else {
                book.failed(id, System.currentTimeMillis())
                val msg = e.message.orEmpty()
                if ("403" in msg || "404" in msg || "410" in msg || "no es audio" in msg) StreamResolver.invalidate(id, useYtDlp = false)   // URL vencida: la próxima vez se pide otra
                playMetrics.retry(id)
            }
        } finally {
            synchronized(this) { if (current === job) current = null }
            playMetrics.prefetchState(book.summary().ifEmpty { "(sin datos)" })
        }
    }
}
