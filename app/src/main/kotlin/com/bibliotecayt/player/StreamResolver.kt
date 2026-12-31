package com.bibliotecayt.player

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.bibliotecayt.App
import com.bibliotecayt.data.EngineMode
import com.bibliotecayt.data.FormatVerdict
import com.bibliotecayt.data.InnerTube
import com.bibliotecayt.data.CacheFile
import com.bibliotecayt.data.ClientHealth
import com.bibliotecayt.data.rungClients
import com.bibliotecayt.data.clientArg
import com.bibliotecayt.data.validClient
import com.bibliotecayt.data.Net
import com.bibliotecayt.data.PLUGIN_REL_PATH
import com.bibliotecayt.data.PLUGIN_SOURCE
import com.bibliotecayt.data.solverCachePrune
import com.bibliotecayt.data.solverCacheWarm
import com.bibliotecayt.data.AudioError
import com.bibliotecayt.data.ErrorSignals
import com.bibliotecayt.data.classifyAudioError
import com.bibliotecayt.data.itagOf
import com.bibliotecayt.data.mediaCacheKey
import com.bibliotecayt.data.playMetrics
import com.bibliotecayt.data.ProbeVerdict
import com.bibliotecayt.data.ResolvePlan
import com.bibliotecayt.data.probeVerdict
import com.bibliotecayt.data.ResolveStats
import com.bibliotecayt.data.Strategy
import com.bibliotecayt.data.StrategyHealth
import com.bibliotecayt.data.UrlCacheStore
import com.bibliotecayt.data.OverrideGuard
import com.bibliotecayt.data.parseBatchOutput
import com.bibliotecayt.data.pickJsRuntimeArg
import com.bibliotecayt.data.shouldAwaitWarm
import com.bibliotecayt.data.warmOrder
import com.bibliotecayt.data.urlExpiryMs
import com.bibliotecayt.data.ytdlpOptionsFor
import com.bibliotecayt.data.urlLooksAlive
import com.bibliotecayt.data.isDirectAudioUrl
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

/** La resolución se canceló a propósito (otra canción tomó el turno, ganó otra vía o el reproductor abandonó la carga): no es una falla de la vía. */
class ResolveCancelled(msg: String) : java.io.InterruptedIOException(msg)
/** yt-dlp estuvo ocupado (con canciones pedidas) todo el tiempo que se esperó: no es un fallo del método. */
class YtBusy(msg: String) : java.io.IOException(msg)

/** La obtención del audio falló (ninguna vía consiguió una URL válida): el reproductor la clasifica como error de extracción. */
class ResolveFailed(msg: String?, cause: Throwable?) : IOException(msg, cause)

/** La URL nueva trae otro formato que el guardado en la caché: se limpia la canción y se reanuda sin mezclar bytes. */
class FormatChangedException(msg: String) : IOException(msg)

/**
 * Convierte "ytstream:<id>" en la URL real de audio justo cuando hace falta.
 *
 * Motor elegido en Ajustes ([EngineMode]):
 *  - Only YouTube-DLP (predeterminado): una escalera de yt-dlp (normal → cliente alternativo → formato compatible), un peldaño a la vez.
 *  - InnerTube primero: VR y embebido; si no consiguen un audio válido, la escalera de yt-dlp como respaldo.
 *  - Carrera: InnerTube y yt-dlp a la vez; gana el primer resultado que REALMENTE responde y el otro se cancela y se libera.
 * La URL se comprueba con una petición mínima antes de entregarla, y la caché también se guarda en disco.
 * Cancelar (otra canción, otra vía ganadora) no cuenta como falla de la vía.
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
    private val cancelledPids = ConcurrentHashMap.newKeySet<String>()       // procesos cortados a propósito: no penalizan la salud de la vía
    private val announced = ConcurrentHashMap.newKeySet<String>()           // canciones que el reproductor está esperando (se les informa el progreso)
    private val formatGuard = com.bibliotecayt.data.FormatGuard()
    private val clientOf = ConcurrentHashMap<String, String>()              // con qué cliente de YouTube salió cada enlace
    private val clientByUrl = ConcurrentHashMap<String, String>()
    // yt-dlp: UNA ejecución a la vez (cada una es un Python de >100 MB: dos juntas aumentan el riesgo de que Android cierre la app)
    private val ytSlot = java.util.concurrent.Semaphore(1)
    private val fgActive = java.util.concurrent.atomic.AtomicInteger(0)      // resoluciones de primer plano esperando o corriendo
    @Volatile private var runningPid: String? = null
    /** Canciones cuyo enlace se está preparando AHORA en segundo plano (si el usuario salta a una, se la espera en vez de cortarla). */
    private val warming = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var runningWarmId: String? = null
    private val watch = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "resolver-watch").apply { isDaemon = true } }
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "resolver").apply { isDaemon = true } }
    private val fast = ThreadLocal<Boolean>()
    @Volatile private var loaded = false

    /** ¿Se está obteniendo ahora mismo el enlace de audio de esta canción? (el reproductor lo usa para no darla por trabada) */
    fun isResolving(id: String): Boolean = id in resolving

    /** ¿Hay alguna extracción en curso (de primer plano o de segundo plano)? */
    fun isBusy(): Boolean = fgActive.get() > 0 || runningPid != null
    fun usesYtdlp(): Boolean = mode() != EngineMode.INNERTUBE

    /** Dentro de [block] (precarga) nunca se lanza yt-dlp: es lento y pesado y no se usa a ciegas. */
    fun <T> fastOnly(block: () -> T): T {
        fast.set(true)
        try { return block() } finally { fast.remove() }
    }

    private fun mode(): EngineMode = EngineMode.of(runCatching { App.settings.engine }.getOrNull())

    /** URL vigente en la caché (sin pedir nada): la precarga y las comprobaciones la usan para no gastar el motor de extracción. */
    fun peekUrl(id: String): String? {
        loadOnce()
        val hit = cache["$id#${NetPolicy.streamQuality()}"] ?: return null
        return hit.first.takeIf { hit.second > System.currentTimeMillis() + 120_000 }
    }

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        if (dataSpec.uri.scheme != "ytstream") return dataSpec
        val id = dataSpec.uri.schemeSpecificPart.trim('/')
        val allowYtDlp = fast.get() != true
        val foreground = allowYtDlp
        if (foreground) announced.add(id)
        try { return dataSpec.withUri(Uri.parse(urlFor(id, allowYtDlp))) } finally { if (foreground) announced.remove(id) }
    }

    /**
     * La URL guardada falló (venció o está atada a otra red): se descarta; en el reintento se usa otra vía.
     * @param otherFormat el formato no es compatible: se prueba primero el peldaño de yt-dlp que pide otro formato.
     */
    fun invalidate(id: String, useYtDlp: Boolean, otherFormat: Boolean = false) {
        // la vía que dio la URL mala se prueba AL FINAL en el reintento: repetirla primero devolvía la misma URL mala
        cache.keys.filter { it.substringBefore('#') == id }.forEach { k ->
            sourceOf.remove(k)?.let { avoid.getOrPut(id) { java.util.concurrent.ConcurrentHashMap.newKeySet() }.add(it) }
            // un enlace recién sacado que ya falla es culpa del cliente que lo dio: la próxima se prueba con otro
            val c = clientOf.remove(k)
            if (c != null && System.currentTimeMillis() - (savedAt[k] ?: 0L) < 5 * 60_000L) clientHealth.fail(c, System.currentTimeMillis())
        }
        cache.keys.removeAll { it.substringBefore('#') == id }
        if (otherFormat) avoid.getOrPut(id) { java.util.concurrent.ConcurrentHashMap.newKeySet() }.apply { add(Strategy.YTDLP); add(Strategy.YTDLP_ALT) }
        persist()
        playMetrics.urlChanged(id)
        if (useYtDlp || otherFormat) ytDlpOnly.add(id)
    }

    /** El cambio de red (Wi-Fi ↔ datos) invalida las URL, que van atadas a la IP. */
    fun onNetworkChanged() {
        cache.clear()
        savedAt.clear()
        sourceOf.clear()
        avoid.clear()
        clientOf.clear()
        clientByUrl.clear()
        // La salud de extractores/clientes es específica de la conexión: no arrastrar fallos de Wi-Fi a datos móviles.
        health.reset()
        clientHealth.clear()
        persistHealth()
        persist()
    }

    /** Corta (a propósito) la ejecución de yt-dlp con ese id de proceso. */
    // duraciones de las últimas extracciones con éxito (en este teléfono): de ahí sale el tope adaptativo de cada ejecución
    private val ytOkMs = ArrayDeque<Long>()
    private fun noteYtOk(ms: Long) = synchronized(ytOkMs) { ytOkMs.addLast(ms); while (ytOkMs.size > 8) ytOkMs.removeFirst() }
    private fun ytTimeoutS(s: Strategy): Long = ResolvePlan.adaptiveYtTimeoutS(s, synchronized(ytOkMs) { ytOkMs.toList() })

    private fun kill(pid: String) {
        cancelledPids.add(pid)
        runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
    }

    /** Corta un proceso de yt-dlp ajeno a la reproducción (por ejemplo una búsqueda que ya no hace falta). */
    fun cancelProcess(pid: String) = kill(pid)

    /**
     * Ejecuta [block] (una ejecución de yt-dlp que no es la resolución de una canción, como la búsqueda) con el turno único de yt-dlp.
     * Nunca corre junto a otra ejecución (cada una es un Python de >100 MB) y le cede el lugar a la canción que el usuario pidió:
     * si esa necesita yt-dlp, esta se corta y quien la llamó puede reintentar.
     */
    fun <T> withYtSlot(pid: String, waitMs: Long = 60_000L, preemptWarm: Boolean = true, block: () -> T): T {
        val until = SystemClock.elapsedRealtime() + waitMs
        if (preemptWarm) runningPid?.takeIf { it.startsWith("warm-") }?.let { kill(it); playMetrics.jobCancelled() }   // lo que pidió la persona pasa antes que la precarga
        while (true) {
            if (fgActive.get() == 0 && ytSlot.tryAcquire()) { if (fgActive.get() == 0) break; ytSlot.release() }
            if (SystemClock.elapsedRealtime() > until) throw YtBusy("yt-dlp está ocupado con otra tarea")
            Thread.sleep(100)
        }
        try {
            runningPid = pid; cancelledPids.remove(pid)
            return block()
        } catch (e: Exception) {
            if (pid in cancelledPids) throw ResolveCancelled("Tarea de yt-dlp cancelada por la canción actual")
            throw e
        } finally {
            if (runningPid == pid) runningPid = null
            cancelledPids.remove(pid)
            ytSlot.release()
        }
    }

    /** Prioridad: la canción actual manda. Corta el lote de segundo plano (la precarga de las siguientes) si está corriendo. */
    fun cancelAhead(keepId: String? = null) {
        val pid = runningPid
        if (keepId != null && runningWarmId == keepId) return            // justo esa canción es la que se está preparando: se la deja terminar
        if (pid != null && pid.startsWith("warm-")) { kill(pid); playMetrics.jobCancelled() }
    }

    /**
     * Desde el toque en una canción: empieza a resolver YA (con prioridad de primer plano, yt-dlp incluido) mientras el servicio
     * se conecta y prepara. Cuando el reproductor pide la URL espera a esta misma resolución, no la repite.
     */
    fun warm(id: String) {
        if (!Security.isVideoId(id)) return
        App.scope.launch { runCatching { urlFor(id) } }
    }

    /**
     * Resuelve por adelantado las próximas canciones de la cola (bloqueante: llamar desde un hilo de fondo).
     * - Si alguna vía rápida de InnerTube sigue sana, se usa (barato).
     * - Si no, UNA sola ejecución de yt-dlp para todas (el arranque de Python y la página del reproductor se pagan una vez).
     * - Prioridad baja: si el usuario pide otra canción, el lote se corta; y nunca corren dos yt-dlp a la vez.
     */
    fun warmAhead(ids: List<String>, onReady: (String) -> Unit = {}) {
        val valid = ids.filter { Security.isVideoId(it) }.distinct()
        if (valid.isEmpty()) return
        runCatching { NetPolicy.check(NetFeature.STREAM) }.onFailure { return }
        loadOnce()
        val q = NetPolicy.streamQuality()
        fun hasUrl(id: String) = (cache["$id#$q"]?.second ?: 0L) > System.currentTimeMillis() + 600_000
        valid.filter { hasUrl(it) }.forEach { onReady(it) }
        var need = warmOrder(valid) { hasUrl(it) }
        if (need.isEmpty()) return
        // En «Only YouTube-DLP» InnerTube no se usa ni de primera opción ni en la precarga.
        val fastOk = mode() != EngineMode.YTDLP && listOf(Strategy.VR, Strategy.EMBED).any { !health.tripped(it, System.currentTimeMillis()) }
        if (fastOk) {
            for (id in need) { runCatching { urlFor(id, fallbackYtDlp = false) }; if (hasUrl(id)) onReady(id) }
            need = warmOrder(need) { hasUrl(it) }
        }
        // De a UNA y la más cercana primero: así la que va a sonar antes queda lista antes (en lote la primera esperaba a la segunda,
        // y si el lote se cortaba se perdía todo). Cada canción espera su turno sin quitárselo a nadie.
        for (id in need) {
            if (!warmOne(id, q)) return
            if (hasUrl(id)) onReady(id)
        }
    }

    /** Prepara el enlace de UNA canción en segundo plano. Devuelve false si hay que dejar de preparar las siguientes. */
    private fun warmOne(id: String, q: String): Boolean {
        val waitUntil = SystemClock.elapsedRealtime() + 90_000L
        while (true) {
            if (fgActive.get() == 0 && ytSlot.tryAcquire()) {
                if (fgActive.get() == 0) break
                ytSlot.release()                              // llegó un pedido de primer plano justo ahora: se le cede
            }
            if (SystemClock.elapsedRealtime() > waitUntil) return false
            try { Thread.sleep(250) } catch (e: InterruptedException) { return false }
        }
        val pid = "warm-${System.nanoTime()}"
        val t0 = SystemClock.elapsedRealtime()
        var warmClient: String? = null
        try {
            runBlocking { App.engine.await() }
            runningPid = pid; runningWarmId = id; warming.add(id)
            if (fgActive.get() > 0) return false             // llegó la canción del usuario mientras se preparaba el motor
            val req = YoutubeDLRequest("https://www.youtube.com/watch?v=$id")
            warmClient = pickClientNow()
            applyYtOptions(req, q, Strategy.YTDLP, warmClient)
            req.addOption("--print", "%(id)s|%(urls)s")
            val killer = watch.schedule(Runnable { kill(pid) }, ytTimeoutS(Strategy.YTDLP) + 10L, TimeUnit.SECONDS)
            val out = try { YoutubeDL.getInstance().execute(req, pid, null).out } finally { killer.cancel(false) }
            val got = parseBatchOutput(out).filterValues { isDirectAudioUrl(it) }
            val now = System.currentTimeMillis()
            for ((gid, url) in got) { val key = "$gid#$q"; cache[key] = url to urlExpiryMs(url, now); savedAt[key] = now; sourceOf[key] = Strategy.YTDLP; clientOf[key] = warmClient ?: "default" }
            if (got.isNotEmpty()) { health.ok(Strategy.YTDLP); clientOk(warmClient); noteYtOk(SystemClock.elapsedRealtime() - t0); ResolveStats.record(Strategy.YTDLP, true, SystemClock.elapsedRealtime() - t0); persist() }
            else if (pid !in cancelledPids) { clientFailed(warmClient); ResolveStats.record(Strategy.YTDLP, false, SystemClock.elapsedRealtime() - t0, "precarga sin resultado") }
            return pid !in cancelledPids
        } catch (e: Exception) {
            // cortado a propósito (el usuario pidió otra canción) no es una falla de yt-dlp, y no tiene sentido seguir con las demás
            if (pid in cancelledPids) return false
            clientFailed(warmClient)
            ResolveStats.record(Strategy.YTDLP, false, SystemClock.elapsedRealtime() - t0, "precarga: " + (e.message ?: e.javaClass.simpleName))
            return true
        } finally {
            warming.remove(id); runningWarmId = null
            if (runningPid == pid) runningPid = null
            cancelledPids.remove(pid)
            ytSlot.release()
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
                // salud de las vías: se conserva entre sesiones salvo que la app se haya actualizado (puede traer un arreglo)
                val ver = App.instance.packageManager.getPackageInfo(App.instance.packageName, 0).versionName.orEmpty()
                if (prefs().getString("health_ver", "") == ver) health.restore(prefs().getString("health", "").orEmpty(), now)
                else {
                    // versión nueva: ni los enlaces guardados ni el cliente «medido» se eligieron con las reglas de ahora
                    prefs().edit().putString("health_ver", ver).remove("health").remove("v1").apply()
                    App.settings.ytClient = ""; App.settings.ytClientDay = 0
                }
                for (e in UrlCacheStore.decode(prefs().getString("v1", "").orEmpty(), now).filter { isDirectAudioUrl(it.url) }) { cache.putIfAbsent(e.key, e.url to e.expiresAt); savedAt[e.key] = e.savedAt }
                formatGuard.restore(prefs().getString("fmt", "").orEmpty())
            }
            loaded = true
        }
    }

    private fun persistHealth() { runCatching { prefs().edit().putString("health", health.export()).apply() } }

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
            // sin red no tiene sentido lanzar motores ni esperar decenas de segundos: se avisa ya y el reproductor espera la conexión
            if (!Net.hasNetwork()) throw IOException("Sin conexión: no se puede obtener el audio")
            if (fallbackYtDlp && id in warming) {
                // esa canción ya se está preparando en segundo plano: cortarla y empezar de cero tira a la basura los segundos invertidos
                val w0 = SystemClock.elapsedRealtime()
                while (shouldAwaitWarm(warming.toSet(), id, SystemClock.elapsedRealtime() - w0)) {
                    try { Thread.sleep(200) } catch (e: InterruptedException) { throw ResolveCancelled("Resolución cancelada") }
                    val h = cache[key]
                    if (h != null && h.second > System.currentTimeMillis() + 120_000) return h.first
                }
            }
            resolving.add(id)
            if (fallbackYtDlp) Prefetcher.cancelAll()        // resolución de primer plano: la precarga de la siguiente le deja la red
            val t0 = SystemClock.elapsedRealtime()
            try {
                val (strategy, r) = resolve(id, q, fallbackYtDlp)
                prune(); cache[key] = r; savedAt[key] = System.currentTimeMillis(); sourceOf[key] = strategy
                if (strategy.isYtDlp) clientOf[key] = clientByUrl.remove(r.first) ?: "default" else clientOf.remove(key)
                avoid[id]?.remove(strategy)
                persist()
                playMetrics.resolved(id, strategy.label, SystemClock.elapsedRealtime() - t0, true)
                guardFormat(id, q, r.first)
                r.first
            } catch (e: FormatChangedException) {
                throw e
            } catch (e: Exception) {
                if (e is ResolveCancelled || e is NetBlocked) throw e
                playMetrics.resolved(id, "", SystemClock.elapsedRealtime() - t0, false, e.message)
                throw ResolveFailed(e.message, e)
            } finally { resolving.remove(id) }
        }
    }

    /**
     * La caché guarda los bytes de UN formato por canción. Si la URL nueva es de otro formato (otra vía u otro peldaño de yt-dlp),
     * se limpia lo guardado de esa canción y se reanuda desde cero con el formato nuevo: nunca se mezclan bytes de dos formatos.
     */
    private fun guardFormat(id: String, q: String, url: String) {
        val key = mediaCacheKey(id, q)
        val verdict = formatGuard.verify(key, itagOf(url))
        if (verdict != FormatVerdict.SAME) runCatching { prefs().edit().putString("fmt", formatGuard.encode()).apply() }
        if (verdict == FormatVerdict.CHANGED) {
            runCatching { MediaCache.removeSong(id) }
            throw FormatChangedException("El formato del audio cambió: se limpia lo guardado y se reanuda")
        }
    }

    private fun resolve(id: String, q: String, fallbackYtDlp: Boolean): Pair<Strategy, Pair<String, Long>> {
        if (!Security.isVideoId(id)) throw IOException("Identificador de video inválido")
        val now = System.currentTimeMillis()
        // el reintento pidió yt-dlp (las vías rápidas ya dieron una URL que no sirvió): va directo a la escalera de yt-dlp
        val retryYt = fallbackYtDlp && ytDlpOnly.remove(id)
        val effective = if (retryYt) EngineMode.YTDLP else mode()
        val plan = ResolvePlan.planFor(effective, health, now, fallbackYtDlp, avoid[id]?.toSet() ?: emptySet())
        // precarga sin ninguna vía rápida sana: no se gasta ni una consulta (de eso se encarga warmAhead con yt-dlp en lote)
        if (plan.isEmpty() || (!fallbackYtDlp && plan.none { !health.tripped(it.strategy, now) })) throw IOException("Sin vía rápida disponible")
        return race(id, q, plan, ResolvePlan.deadlineMs(effective))
    }

    private fun isCancel(e: Throwable): Boolean {
        var c: Throwable? = e
        var n = 0
        while (c != null && n++ < 6) { if (c is ResolveCancelled || c is InterruptedException || c is java.io.InterruptedIOException) return true; c = c.cause }
        return false
    }

    private inline fun <T> timed(s: Strategy, block: () -> T): T {
        val t0 = SystemClock.elapsedRealtime()
        try {
            val r = block()
            val hadFails = health.consecutiveFails(s) > 0
            health.ok(s); ResolveStats.record(s, true, SystemClock.elapsedRealtime() - t0)
            if (hadFails) persistHealth()
            return r
        } catch (e: Exception) {
            // cancelar (otra canción, otra vía ganó, el reproductor abandonó la carga) NO es una falla de la vía
            if (e !is NetBlocked && !isCancel(e)) { health.fail(s, System.currentTimeMillis()); persistHealth(); ResolveStats.record(s, false, SystemClock.elapsedRealtime() - t0, e.message ?: e.javaClass.simpleName) }
            throw e
        }
    }

    /**
     * Pasos del plan. Los de retardo cero arrancan a la vez (carrera); los demás, cuando el reloj lo indica o cuando falló todo lo anterior.
     * Gana el primer resultado que REALMENTE responde; el resto se cancela y se libera (procesos, conexiones, turno de yt-dlp).
     */
    private fun race(id: String, q: String, steps: List<com.bibliotecayt.data.PlanStep>, deadlineMs: Long): Pair<Strategy, Pair<String, Long>> {
        val ecs = ExecutorCompletionService<Pair<Strategy, Pair<String, Long>>>(pool)
        val futures = ArrayList<Future<Pair<Strategy, Pair<String, Long>>>>()
        val ytPid = "res-$id-${System.nanoTime()}"
        val t0 = SystemClock.elapsedRealtime()
        val deadline = t0 + deadlineMs
        var next = 0; var running = 0; var lastErr: Exception? = null
        val ytTotal = steps.count { it.strategy.isYtDlp }
        var ytStarted = 0
        fun startStep(step: com.bibliotecayt.data.PlanStep) {
            if (step.strategy.isYtDlp) {
                ytStarted++
                if (ytStarted > 1 && id in announced) PlaybackStatus.info("Probando otra forma de obtener el audio…")
            }
            val task = java.util.concurrent.Callable<Pair<Strategy, Pair<String, Long>>> {
                val s = step.strategy
                s to when (s) {
                    Strategy.VR -> timed(s) { probed(id, s, InnerTube.audioUrlVr(id, q)) }
                    Strategy.EMBED -> timed(s) { probed(id, s, InnerTube.audioUrlEmbed(id, q)) }
                    else -> timed(s) { viaYtDlp(id, q, ytPid, s) }
                }
            }
            futures.add(ecs.submit(task))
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
                val done = try { ecs.poll(wait, TimeUnit.MILLISECONDS) } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()            // el reproductor abandonó la carga: se propaga como cancelación
                    throw ResolveCancelled("Resolución cancelada")
                } ?: continue
                running--
                try { return done.get() }
                catch (e: ExecutionException) {
                    val c = e.cause
                    if (c is NetBlocked) throw c
                    if (c is ResolveCancelled) throw c             // otra canción tomó el turno: no tiene sentido seguir con la escalera
                    lastErr = (c as? Exception) ?: IOException(c?.message ?: "Error al resolver el audio")
                    // sin red no se prueban más motores: el motivo no es de la vía y no se arregla cambiando de motor
                    if (!Net.hasNetwork()) throw IOException("Sin conexión: no se puede obtener el audio", lastErr)
                }
            }
        } finally {
            val losers = futures.count { !it.isDone }
            for (f in futures) if (!f.isDone) f.cancel(true)
            kill(ytPid)                                              // si yt-dlp sigue vivo, se corta y se libera su turno
            if (losers > 0) playMetrics.jobCancelled()
            // el proceso ya no existe: la marca de «cortado a propósito» se retira un instante después, cuando el hilo la haya leído
            watch.schedule(Runnable { cancelledPids.remove(ytPid) }, 3L, TimeUnit.SECONDS)
        }
    }

    /** Petición mínima (2 bytes) con el mismo User-Agent del reproductor: descubre URL con 403/404 ANTES de entregarlas. */
    private fun probed(id: String, s: Strategy, r: Pair<String, Long>): Pair<String, Long> {
        if (!ResolvePlan.shouldProbe(health, s)) return r
        val t0 = SystemClock.elapsedRealtime()
        val c = URL(r.first).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000; c.readTimeout = 6000; c.instanceFollowRedirects = true
            c.setRequestProperty("Range", "bytes=0-1"); c.setRequestProperty("User-Agent", InnerTube.UA_VR)
            var code: Int? = null; var timedOut = false
            try { code = c.responseCode } catch (e: java.net.SocketTimeoutException) { timedOut = true } catch (e: java.io.InterruptedIOException) { if (Thread.currentThread().isInterrupted) throw ResolveCancelled("Resolución cancelada"); timedOut = true }
            playMetrics.probed(id, SystemClock.elapsedRealtime() - t0)
            when (probeVerdict(code, if (code != null) c.contentType else null, timedOut)) {
                ProbeVerdict.BAD -> {
                    // 200/206 es una respuesta correcta: ahí el problema es QUÉ mandó el servidor, y eso es lo que hay que decir
                    if (code == 200 || code == 206) throw IOException("La URL de audio no es audio (${c.contentType ?: "tipo desconocido"})")
                    if (code != null) playMetrics.httpError(id, code)
                    throw IOException(if (code != null) "La URL de audio respondió HTTP $code" else "No se pudo comprobar la URL de audio")
                }
                else -> {}   // GOOD o INCONCLUSIVE (red lenta / servidor ocupado): se entrega y decide el reproductor
            }
        } finally { runCatching { c.disconnect() } }
        return r
    }

    /** En filesDir y no en cacheDir: los «limpiadores» de los fabricantes vacían cacheDir y yt-dlp rehacía todo cada vez. */
    fun ytCacheDir(): String = java.io.File(App.instance.filesDir, "ytdlp-cache").apply { mkdirs() }.absolutePath

    /**
     * Carpeta de plugins de yt-dlp con el de Arcadia (activa la caché del reproductor ya procesado: ver YtPlugin.kt). null si no se pudo
     * escribir: entonces todo sigue como antes. Se vuelve a escribir solo si cambió su contenido.
     */
    val pluginDirArg: String? by lazy {
        runCatching {
            val root = java.io.File(App.instance.filesDir, "yt-dlp-plugins")
            val f = java.io.File(root, PLUGIN_REL_PATH)
            if (!f.isFile || f.readText() != PLUGIN_SOURCE) { f.parentFile!!.mkdirs(); f.writeText(PLUGIN_SOURCE) }
            root.absolutePath
        }.getOrNull()
    }

    private fun solverFiles(): List<CacheFile> =
        java.io.File(ytCacheDir()).walkTopDown().filter { it.isFile && it.parentFile?.name == "challenge-solver" }
            .map { CacheFile(it.absolutePath, it.length(), it.lastModified()) }.toList()

    private fun pruneSolverCache() = runCatching {
        for (n in solverCachePrune(solverFiles(), System.currentTimeMillis())) java.io.File(n).delete()
    }

    /**
     * Motor de JavaScript para el desafío de YouTube. yt-dlp solo activa «deno» por defecto; si la biblioteca empaquetó QuickJS se lo
     * pedimos explícitamente. Solo se usa si de verdad se puede ejecutar (`--version`); si no, se deja todo como estaba.
     */
    val jsRuntimeArg: String? by lazy {
        runCatching {
            val dir = java.io.File(App.instance.applicationInfo.nativeLibraryDir)
            val arg = pickJsRuntimeArg(dir.absolutePath, dir.list()?.toList().orEmpty()) ?: return@lazy null
            val path = arg.substringAfter(':')
            val p = ProcessBuilder(path, "--version").redirectErrorStream(true).start()
            // sin waitFor(tiempo)/destroyForcibly: son de la API 26 y la app llega a la 24
            var code: Int? = null
            val end = SystemClock.elapsedRealtime() + 3_000
            while (code == null && SystemClock.elapsedRealtime() < end) {
                code = try { p.exitValue() } catch (e: IllegalThreadStateException) { null }
                if (code == null) Thread.sleep(50)
            }
            if (code == null) { p.destroy(); return@lazy null }
            if (code == 0) arg else null
        }.getOrNull()
    }

    /** ¿La URL de audio responde de verdad? Pide 2 bytes con el mismo agente de usuario con el que reproduce el reproductor. */
    fun probeUrl(url: String): Boolean = try {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000; c.readTimeout = 6000; c.instanceFollowRedirects = true
            c.setRequestProperty("Range", "bytes=0-1"); c.setRequestProperty("User-Agent", InnerTube.UA_VR)
            urlLooksAlive(c.responseCode, c.contentType)
        } finally { c.disconnect() }
    } catch (e: Exception) { false }

    @Volatile private var prewarmed = false

    /**
     * Medido: el primer arranque de yt-dlp tardó 10–16 s y los siguientes ~3 s, porque Android saca de la memoria los archivos de Python
     * y yt-dlp. Se los vuelve a leer una vez al abrir la app (arrancar `--version`, sin red) para que la primera canción no pague eso.
     * Cede el lugar a cualquier canción que se pida y no corre si el sistema ya anda con poca memoria.
     */
    fun prewarmEngine() {
        if (prewarmed) return
        prewarmed = true
        val am = App.instance.getSystemService(android.app.ActivityManager::class.java) ?: return
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        if (mi.lowMemory || mode() == EngineMode.INNERTUBE) return
        Thread({
            try {
                Thread.sleep(3_000)                                   // que la pantalla termine de armarse primero
                val pid = "warm-boot-${System.nanoTime()}"
                // Con la caché del reproductor fría, una extracción de verdad la deja lista (la primera canción deja de pagar ~15 s) y además
                // calienta Python y QuickJS. Con la caché lista basta con arrancar el programa. Solo si el modo de consumo permite streaming.
                val cold = !solverCacheWarm(solverFiles(), System.currentTimeMillis()) && runCatching { NetPolicy.check(NetFeature.STREAM) }.isSuccess && Net.hasNetwork()
                withYtSlot(pid, waitMs = 20_000L, preemptWarm = false) {
                    runBlocking { App.engine.await() }
                    val killer = watch.schedule(Runnable { kill(pid) }, if (cold) 150L else 40L, TimeUnit.SECONDS)
                    try {
                        val req = if (cold) diagRequest("https://www.youtube.com/watch?v=jNQXAC9IVRw", Strategy.YTDLP, listOf("-g" to null))
                                  else diagRequest(null, Strategy.YTDLP, listOf("--version" to null))
                        YoutubeDL.getInstance().execute(req, pid, null)
                    } finally { killer.cancel(false) }
                }
                pruneSolverCache()
            } catch (e: Throwable) { /* es solo un calentamiento: si algo falla no pasa nada */ }
        }, "ytdlp-prewarm").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    /** Pedido de yt-dlp con las opciones de la app (para el diagnóstico). [url] nulo = solo arrancar el programa. */
    fun diagRequest(url: String?, strategy: Strategy, extra: List<Pair<String, String?>> = emptyList(), client: String? = null): YoutubeDLRequest {
        val req = if (url == null) YoutubeDLRequest(emptyList<String>()) else YoutubeDLRequest(url)
        if (url != null) applyYtOptions(req, NetPolicy.streamQuality(), strategy, client)
        for ((k, v) in extra) if (v == null) req.addOption(k) else req.addOption(k, v)
        return req
    }

    /** Cliente de YouTube elegido por «Medir y optimizar yt-dlp» (null = el método normal). */
    private fun currentClient(): String? = App.settings.ytClient.takeIf { it.isNotBlank() }

    private val overrideGuard = OverrideGuard()
    private val clientHealth = ClientHealth()

    /** El cliente de YouTube a usar AHORA (null = los de yt-dlp): el que anda; el que acaba de fallar se aparta. */
    private fun pickClientNow(): String? = rungClients(currentClient(), clientHealth, System.currentTimeMillis()).firstOrNull()?.takeIf { it != "default" }
    /** Clientes a probar para leer un link o descargar (mejor primero, hasta 3; null = los de yt-dlp). Mismo criterio de salud que el reproductor. */
    fun clientsForTools(): List<String?> =
        rungClients(currentClient(), clientHealth, System.currentTimeMillis()).map { it.takeIf { c -> c != "default" } }.ifEmpty { listOf(null) }

    /** Opciones comunes de yt-dlp fuera del reproductor: caché propia, motor JavaScript, complemento del caché y el cliente elegido. */
    fun applyToolOptions(req: YoutubeDLRequest, client: String?) {
        req.addOption("--cache-dir", ytCacheDir())
        if (client != null && validClient(client)) req.addOption("--extractor-args", clientArg(client))
        jsRuntimeArg?.let { req.addOption("--js-runtimes", it) }
        pluginDirArg?.let { req.addOption("--plugin-dirs", it) }
    }

    /** Avisa a la salud de clientes cómo le fue a un cliente fuera del reproductor (para que el próximo intento use otro). */
    fun toolClientResult(client: String?, ok: Boolean) { if (ok) clientOk(client) else clientFailed(client) }

    private fun clientOk(c: String?) = clientHealth.ok(c ?: "default", System.currentTimeMillis())
    private fun clientFailed(c: String?) = clientHealth.fail(c ?: "default", System.currentTimeMillis())

    /** Si el cliente elegido falla varias veces seguidas se lo abandona y se vuelve al método normal (y se podrá volver a medir). */
    private fun overrideFailed() {
        if (overrideGuard.failed()) { App.settings.ytClient = ""; App.settings.ytClientDay = 0; overrideGuard.reset() }
    }

    private fun applyYtOptions(req: YoutubeDLRequest, quality: String, s: Strategy = Strategy.YTDLP, client: String? = pickClientNow()) {
        for ((k, v) in ytdlpOptionsFor(s, quality, ytCacheDir(), client)) if (v == null) req.addOption(k) else req.addOption(k, v)
        jsRuntimeArg?.let { req.addOption("--js-runtimes", it) }
        pluginDirArg?.let { req.addOption("--plugin-dirs", it) }
    }

    /**
     * yt-dlp en primer plano (la canción que el usuario pidió): una sola ejecución con el peldaño de la escalera indicado.
     * Corta cualquier otra ejecución en curso (un lote de segundo plano, o una canción que el usuario ya abandonó) y espera su turno.
     */
    private fun viaYtDlp(id: String, quality: String, pid: String, strategy: Strategy): Pair<String, Long> {
        val client = pickClientNow()                      // el mejor cliente ahora: si el anterior falló, ya quedó apartado
        val usingOverride = client != null && client == currentClient()
        try {
            runBlocking { App.engine.await() }
            fgActive.incrementAndGet()
            runningPid?.let { other -> if (other != pid) kill(other) }
            try { ytSlot.acquire() } catch (e: InterruptedException) { fgActive.decrementAndGet(); throw e }
            try {
                runningPid = pid
                cancelledPids.remove(pid)
                val timedOut = AtomicBoolean(false)
                val tStart = SystemClock.elapsedRealtime()
                val req = YoutubeDLRequest("https://www.youtube.com/watch?v=$id")
                applyYtOptions(req, quality, strategy, client)
                req.addOption("-g")
                // yt-dlp no puede quedarse colgado para siempre: pasado el tope se corta el proceso
                val killer = watch.schedule(Runnable {
                    timedOut.set(true)
                    runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
                }, ytTimeoutS(strategy), TimeUnit.SECONDS)
                val out = try { YoutubeDL.getInstance().execute(req, pid, null).out }
                    catch (e: Exception) {
                        if (pid in cancelledPids && !timedOut.get()) throw ResolveCancelled("yt-dlp cancelado")
                        throw if (timedOut.get()) IOException("yt-dlp tardó demasiado", e) else e
                    }
                    finally { killer.cancel(false) }
                val url = out.lines().map { it.trim() }.firstOrNull { it.startsWith("https://") && isDirectAudioUrl(it) }
                    ?: throw IOException("No se obtuvo la URL de audio")
                noteYtOk(SystemClock.elapsedRealtime() - tStart)
                val result = probed(id, strategy, url to urlExpiryMs(url, System.currentTimeMillis()))
                clientOk(client)
                clientByUrl[url] = client ?: "default"
                if (usingOverride) overrideGuard.ok()
                return result
            } finally {
                if (runningPid == pid) runningPid = null
                ytSlot.release()
                fgActive.decrementAndGet()
            }
        } catch (e: ResolveCancelled) {
            throw e
        } catch (e: IOException) {
            clientFailed(client)
            if (usingOverride) overrideFailed()
            throw e
        } catch (e: InterruptedException) {
            throw ResolveCancelled("Resolución cancelada")
        } catch (e: Exception) {
            clientFailed(client)
            if (usingOverride) overrideFailed()
            throw IOException(e.message ?: "Error al resolver el audio", e)
        }
    }

    /** Clasifica un error de resolución con la clasificación central. */
    fun classify(e: Throwable): AudioError =
        classifyAudioError(ErrorSignals(message = generateSequence(e) { it.cause }.take(5).mapNotNull { it.message }.joinToString(" | "), fromExtraction = true))
}
