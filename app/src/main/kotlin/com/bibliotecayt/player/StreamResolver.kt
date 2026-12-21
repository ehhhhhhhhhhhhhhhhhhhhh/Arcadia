package com.bibliotecayt.player

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.bibliotecayt.App
import com.bibliotecayt.data.InnerTube
import com.bibliotecayt.data.ProbeVerdict
import com.bibliotecayt.data.ResolvePlan
import com.bibliotecayt.data.probeVerdict
import com.bibliotecayt.data.ResolveStats
import com.bibliotecayt.data.Strategy
import com.bibliotecayt.data.StrategyHealth
import com.bibliotecayt.data.UrlCacheStore
import com.bibliotecayt.data.urlLooksAlive
import com.bibliotecayt.data.NetBlocked
import com.bibliotecayt.data.NetFeature
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.Security
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import android.os.SystemClock
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Future
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Convierte "ytstream:<id>" en la URL real de audio justo cuando hace falta.
 *
 * Vías: InnerTube VR, InnerTube embebido y yt-dlp. Corren en CARRERA escalonada (no en serie): la primera que entrega una URL
 * que responde gana y las demás se cancelan. Una vía caída pasa al final (interruptor) para no frenar cada canción.
 * La URL se comprueba con una petición mínima antes de entregarla, y la caché también se guarda en disco (sobrevive al cierre
 * del proceso: al reanudar suena en segundos).
 */
@OptIn(UnstableApi::class)
object StreamResolver : ResolvingDataSource.Resolver {
    private val cache = ConcurrentHashMap<String, Pair<String, Long>>()
    private val savedAt = ConcurrentHashMap<String, Long>()
    private val sourceOf = ConcurrentHashMap<String, Strategy>()           // qué vía dio la URL guardada de cada «id#calidad»
    private val avoid = ConcurrentHashMap<String, MutableSet<Strategy>>()    // vías que dieron una URL mala para esa canción
    private val locks = ConcurrentHashMap<String, Any>()
    private val ytDlpOnly = ConcurrentHashMap.newKeySet<String>()
    private val resolving = ConcurrentHashMap.newKeySet<String>()
    private val health = StrategyHealth()
    private const val YTDLP_TIMEOUT_S = 32L
    private val watch = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "resolver-watch").apply { isDaemon = true } }
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "resolver").apply { isDaemon = true } }
    private val fast = ThreadLocal<Boolean>()
    @Volatile private var loaded = false

    /** ¿Se está obteniendo ahora mismo el enlace de audio de esta canción? (el reproductor lo usa para no darla por trabada) */
    fun isResolving(id: String): Boolean = id in resolving

    /** Dentro de [block] (precarga) nunca se lanza yt-dlp: es lento y pesado y no se usa a ciegas. */
    fun <T> fastOnly(block: () -> T): T {
        fast.set(true)
        try { return block() } finally { fast.remove() }
    }

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        if (dataSpec.uri.scheme != "ytstream") return dataSpec
        val allowYtDlp = fast.get() != true
        return dataSpec.withUri(Uri.parse(urlFor(dataSpec.uri.schemeSpecificPart.trim('/'), allowYtDlp)))
    }

    /** La URL guardada falló (venció o está atada a otra red): se descarta; en el reintento se usa otra vía. */
    fun invalidate(id: String, useYtDlp: Boolean) {
        // la vía que dio la URL mala se prueba AL FINAL en el reintento: repetirla primero devolvía la misma URL mala
        cache.keys.filter { it.substringBefore('#') == id }.forEach { k -> sourceOf.remove(k)?.let { avoid.getOrPut(id) { java.util.concurrent.ConcurrentHashMap.newKeySet() }.add(it) } }
        cache.keys.removeAll { it.substringBefore('#') == id }
        persist()
        if (useYtDlp) ytDlpOnly.add(id)
    }

    /** El cambio de red (Wi-Fi ↔ datos) invalida las URL, que van atadas a la IP. */
    fun onNetworkChanged() { cache.clear(); savedAt.clear(); sourceOf.clear(); avoid.clear(); persist() }

    /**
     * Resuelve la URL en segundo plano, sin bloquear a nadie: cuando el reproductor la pide ya está lista (o espera a esta misma
     * resolución en vez de repetirla). Solo usa las vías rápidas (InnerTube).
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

    // ---------- caché en disco ----------
    private fun prefs() = App.instance.getSharedPreferences("stream_cache", android.content.Context.MODE_PRIVATE)

    private fun loadOnce() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                val now = System.currentTimeMillis()
                for (e in UrlCacheStore.decode(prefs().getString("v1", "").orEmpty(), now)) { cache.putIfAbsent(e.key, e.url to e.expiresAt); savedAt[e.key] = e.savedAt }
            }
            loaded = true
        }
    }

    private fun persist() {
        runCatching {
            val now = System.currentTimeMillis()
            val entries = cache.entries.map { UrlCacheStore.Entry(it.key, it.value.first, it.value.second, savedAt[it.key] ?: now) }
            prefs().edit().putString("v1", UrlCacheStore.encode(entries)).apply()
        }
    }

    /** La URL guardada es de una calidad concreta: si cambia la calidad (por ejemplo, pasás de Wi-Fi a datos), se pide otra. */
    fun urlFor(id: String, fallbackYtDlp: Boolean = true): String = synchronized(locks.getOrPut(id) { Any() }) {
        NetPolicy.check(NetFeature.STREAM)
        loadOnce()
        val q = NetPolicy.streamQuality()
        val key = "$id#$q"
        val hit = cache[key]
        if (hit != null && hit.second > System.currentTimeMillis() + 120_000) hit.first
        else {
            resolving.add(id)
            try {
                resolve(id, q, fallbackYtDlp).also { (strategy, r) ->
                    prune(); cache[key] = r; savedAt[key] = System.currentTimeMillis(); sourceOf[key] = strategy
                    if (strategy != Strategy.YTDLP) avoid.remove(id)
                    persist()
                }.second.first
            } finally { resolving.remove(id) }
        }
    }

    private fun resolve(id: String, q: String, fallbackYtDlp: Boolean): Pair<Strategy, Pair<String, Long>> {
        if (!Security.isVideoId(id)) throw IOException("Identificador de video inválido")
        // el reintento pidió yt-dlp (las vías rápidas ya dieron una URL que no sirvió): va directo
        if (fallbackYtDlp && ytDlpOnly.remove(id)) return Strategy.YTDLP to timed(Strategy.YTDLP) { viaYtDlp(id, q, "res-$id-${System.nanoTime()}") }
        return race(id, q, ResolvePlan.plan(health, SystemClock.elapsedRealtime(), fallbackYtDlp, avoid[id]?.toSet() ?: emptySet()))
    }

    private inline fun <T> timed(s: Strategy, block: () -> T): T {
        val t0 = SystemClock.elapsedRealtime()
        try {
            val r = block()
            health.ok(s); ResolveStats.record(s, true, SystemClock.elapsedRealtime() - t0)
            return r
        } catch (e: Exception) {
            if (e !is NetBlocked) { health.fail(s, SystemClock.elapsedRealtime()); ResolveStats.record(s, false, SystemClock.elapsedRealtime() - t0, e.message ?: e.javaClass.simpleName) }
            throw e
        }
    }

    /** Vías en carrera escalonada: gana la primera que entrega una URL que responde; las demás se cancelan. */
    private fun race(id: String, q: String, steps: List<com.bibliotecayt.data.PlanStep>): Pair<Strategy, Pair<String, Long>> {
        val ecs = ExecutorCompletionService<Pair<Strategy, Pair<String, Long>>>(pool)
        val futures = ArrayList<Future<Pair<Strategy, Pair<String, Long>>>>()
        val ytPid = "res-$id-${System.nanoTime()}"
        val t0 = SystemClock.elapsedRealtime()
        val deadline = t0 + ResolvePlan.DEADLINE_MS
        var next = 0; var running = 0; var lastErr: Exception? = null
        fun startStep(step: com.bibliotecayt.data.PlanStep) {
            futures.add(ecs.submit(java.util.concurrent.Callable<Pair<Strategy, Pair<String, Long>>> {
                step.strategy to when (step.strategy) {
                    Strategy.VR -> timed(Strategy.VR) { probed(Strategy.VR, InnerTube.audioUrlVr(id, q)) }
                    Strategy.EMBED -> timed(Strategy.EMBED) { probed(Strategy.EMBED, InnerTube.audioUrlEmbed(id, q)) }
                    Strategy.YTDLP -> timed(Strategy.YTDLP) { viaYtDlp(id, q, ytPid) }
                }
            }))
            running++
        }
        try {
            while (true) {
                val now = SystemClock.elapsedRealtime()
                if (now >= deadline) throw IOException("Se agotó el tiempo para obtener el audio", lastErr)
                while (next < steps.size && now - t0 >= steps[next].delayMs) startStep(steps[next++])
                if (running == 0) { if (next < steps.size) startStep(steps[next++]) else throw (lastErr ?: IOException("No se pudo obtener el audio")) }
                val untilNext = if (next < steps.size) steps[next].delayMs - (now - t0) else Long.MAX_VALUE
                val wait = minOf(deadline - now, untilNext).coerceAtLeast(1L)
                val done = ecs.poll(wait, TimeUnit.MILLISECONDS) ?: continue
                running--
                try { return done.get() }
                catch (e: ExecutionException) {
                    val c = e.cause
                    if (c is NetBlocked) throw c
                    lastErr = (c as? Exception) ?: IOException(c?.message ?: "Error al resolver el audio")
                }
            }
        } finally {
            for (f in futures) if (!f.isDone) f.cancel(true)
            runCatching { YoutubeDL.getInstance().destroyProcessById(ytPid) }     // si yt-dlp sigue vivo, se corta
        }
    }

    /** Petición mínima (2 bytes) con el mismo User-Agent del reproductor: descubre URL con 403/404 ANTES de entregarlas. */
    private fun probed(s: Strategy, r: Pair<String, Long>): Pair<String, Long> {
        if (!ResolvePlan.shouldProbe(health, s)) return r
        val c = URL(r.first).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000; c.readTimeout = 6000; c.instanceFollowRedirects = true
            c.setRequestProperty("Range", "bytes=0-1"); c.setRequestProperty("User-Agent", InnerTube.UA_VR)
            var code: Int? = null; var timedOut = false
            try { code = c.responseCode } catch (e: java.net.SocketTimeoutException) { timedOut = true } catch (e: java.io.InterruptedIOException) { timedOut = true }
            when (probeVerdict(code, if (code != null) c.contentType else null, timedOut)) {
                ProbeVerdict.BAD -> throw IOException(if (code != null) "La URL de audio respondió HTTP $code" else "No se pudo comprobar la URL de audio")
                else -> {}   // GOOD o INCONCLUSIVE (red lenta / servidor ocupado): se entrega y decide el reproductor
            }
        } finally { runCatching { c.disconnect() } }
        return r
    }

    private fun viaYtDlp(id: String, quality: String, pid: String): Pair<String, Long> {
        try {
            runBlocking { App.engine.await() }
            val timedOut = AtomicBoolean(false)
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
                // yt-dlp no puede quedarse colgado para siempre: pasado el tope se corta el proceso y se avisa del error.
                val killer = watch.schedule(Runnable {
                    timedOut.set(true)
                    runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
                }, YTDLP_TIMEOUT_S, TimeUnit.SECONDS)
                try { return YoutubeDL.getInstance().execute(req, pid, null).out } finally { killer.cancel(false) }
            }
            val out = try { run(true) } catch (e: Exception) { if (timedOut.get() || Thread.currentThread().isInterrupted) throw IOException("yt-dlp cancelado o demasiado lento", e) else run(false) }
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
