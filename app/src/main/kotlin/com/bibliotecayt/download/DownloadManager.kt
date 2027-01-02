package com.bibliotecayt.download

import com.bibliotecayt.data.totalLength
import com.bibliotecayt.data.DL_CHUNK_RETRIES
import com.bibliotecayt.data.DL_CHUNK
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.bibliotecayt.App
import com.bibliotecayt.data.Enrich
import com.bibliotecayt.data.Net
import com.bibliotecayt.data.NetBlocked
import com.bibliotecayt.data.NetFeature
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.Security
import com.bibliotecayt.data.Track
import com.bibliotecayt.data.MAX_DL_ATTEMPTS
import com.bibliotecayt.data.backoffMs
import com.bibliotecayt.data.downscaleCover
import com.bibliotecayt.data.isRetryable
import com.bibliotecayt.data.validateDownload
import com.bibliotecayt.data.downloadErrorSummary
import com.bibliotecayt.player.MediaCache
import com.bibliotecayt.player.StreamResolver
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.bibliotecayt.data.md5
import com.bibliotecayt.data.safeName
import com.yausername.youtubedl_android.YoutubeDL
import com.bibliotecayt.data.looksLikeBotWall
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class Status { QUEUED, RUNNING, DONE, ERROR, CANCELED }

/** original = M4A tal cual lo entrega YouTube (~4 MB por tema) · saver = MP3 96k · min = MP3 64k */
fun audioSpec(q: String): Pair<String, String> = when (q) {
    "saver" -> "mp3" to "96"
    "min" -> "mp3" to "64"
    else -> "m4a" to "best"
}

data class DlJob(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val thumbUrl: String?,
    val durationSec: Long,
    val isVideo: Boolean,
    val audioFormat: String,
    val audioBitrate: String,
    val height: Int,
    val squareCover: Boolean = false,
    val year: Int = 0,
    val genre: String? = null,
    val trackNo: Int = 0,
    val label: String? = null,
    val status: Status = Status.QUEUED,
    val progress: Float = 0f,
    val etaSec: Long = 0,
    val error: String? = null,
    val note: String? = null          // aviso mientras corre (por ejemplo "Reintentando en 15 s…")
) {
    val qualityLabel: String
        get() = when {
            isVideo -> if (height > 0) "MP4 ${height}p" else "MP4 máx."
            audioFormat == "mp3" -> "MP3 " + (if (audioBitrate == "best") "máx." else audioBitrate + "k")
            else -> audioFormat.uppercase()
        }
}

/** Copia el archivo final a la carpeta elegida por el usuario (Storage Access Framework). */
object SafWriter {
    private fun mime(ext: String) = when (ext.lowercase()) {
        "m4a" -> "audio/mp4"; "mp3" -> "audio/mpeg"; "opus", "ogg" -> "audio/ogg"
        "mp4" -> "video/mp4"; "mkv" -> "video/x-matroska"; "webm" -> "video/webm"
        else -> "application/octet-stream"
    }

    @Synchronized
    fun copy(tree: Uri, subdirs: List<String>, base: String, src: File): String {
        val ctx = App.instance
        var dir = DocumentFile.fromTreeUri(ctx, tree) ?: error("La carpeta elegida ya no está disponible")
        for (d in subdirs) {
            dir = dir.findFile(d)?.takeIf { it.isDirectory } ?: dir.createDirectory(d) ?: error("No se pudo crear la carpeta $d")
        }
        var name = base
        var n = 1
        while (dir.findFile("$name.${src.extension}") != null) name = "$base (${n++})"
        val f = dir.createFile(mime(src.extension), name) ?: error("No se pudo crear el archivo")
        ctx.contentResolver.openOutputStream(f.uri)!!.use { o -> src.inputStream().use { it.copyTo(o) } }
        return f.uri.toString()
    }
}

/** Señal interna: la canción volvió a la cola por el aviso anti-bot de YouTube (no es un error). */
private class BotWallRequeue(val waitMs: Long) : RuntimeException("anti-bot")

object DownloadManager {
    private val _jobs = MutableStateFlow<List<DlJob>>(emptyList())
    // Protege directorios mientras un trabajo ejecuta yt-dlp/copia el archivo, incluso si el usuario lo cancela.
    private val workingTmpIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Bytes de directorios temporales que se pueden limpiar sin tocar trabajos en cola o en ejecución. */
    @Synchronized
    fun cleanableTemporaryBytes(): Long {
        val protected = _jobs.value.filter { it.status == Status.QUEUED || it.status == Status.RUNNING }
            .mapTo(HashSet()) { it.id }.apply { addAll(workingTmpIds) }
        return File(App.mediaRoot(), ".tmp").listFiles().orEmpty()
            .filter { it.name !in protected }
            .sumOf { entry -> entry.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
    }

    /** Elimina únicamente directorios temporales inactivos. pump/enqueue comparten el monitor de este objeto. */
    @Synchronized
    fun cleanTemporaryDirectories(): Long {
        val protected = _jobs.value.filter { it.status == Status.QUEUED || it.status == Status.RUNNING }
            .mapTo(HashSet()) { it.id }.apply { addAll(workingTmpIds) }
        var deleted = 0L
        File(App.mediaRoot(), ".tmp").listFiles().orEmpty().forEach { entry ->
            if (entry.name in protected) return@forEach
            val bytes = entry.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            if (entry.deleteRecursively()) deleted += bytes
        }
        return deleted
    }
    val jobs: StateFlow<List<DlJob>> = _jobs

    private val infoCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Ids de video con descarga en curso (barato de observar desde listas largas). */
    val activeIds: StateFlow<Set<String>> by lazy {
        _jobs.map { l -> l.filter { it.status == Status.QUEUED || it.status == Status.RUNNING }.map { it.videoId }.toSet() }
            .distinctUntilChanged()
            .stateIn(App.scope, SharingStarted.Eagerly, emptySet())
    }

    @Synchronized
    fun enqueue(job0: DlJob, infoJson: String? = null) {
        // Seguridad: solo enlaces http(s) válidos (los http se llevan a https); nunca algo que parezca una opción de comando.
        val url = Security.cleanUrl(job0.url)
        if (url == null || (job0.videoId.isNotBlank() && !Security.isVideoId(job0.videoId) && job0.videoId.length == 11)) {
            com.bibliotecayt.data.toast("El enlace no es válido")
            return
        }
        val job = if (url == job0.url) job0 else job0.copy(url = url)
        if (!job.isVideo && App.settings.skipDuplicates && job.videoId.isNotBlank() && job.videoId in com.bibliotecayt.data.Saved.ids.value) {
            com.bibliotecayt.data.toast("Ya está en tu biblioteca")
            return
        }
        if (infoJson != null) infoCache[job.id] = infoJson
        _jobs.update { it + job }
        startService()
        pump()
        warmQueued()
    }

    private val warmBusy = java.util.concurrent.atomic.AtomicBoolean(false)

    /** ¿Esta descarga usa la vía rápida (audio original directo)? */
    private fun isFast(j: DlJob) = com.bibliotecayt.data.useFastDownload(App.settings.dlFast, j.isVideo, j.audioFormat, Security.isVideoId(j.videoId))

    /**
     * Mientras se baja una canción, se van resolviendo las URLs de las siguientes de la cola (de a una, sin molestar a la reproducción):
     * cuando les toca, la URL ya está lista y la descarga empieza al instante. Las que ya están completas en la caché de
     * reproducción no necesitan URL.
     */
    private fun warmQueued() {
        val ids = _jobs.value.filter { (it.status == Status.QUEUED || it.status == Status.RUNNING) && isFast(it) }
            .map { it.videoId }.distinct().filterNot { MediaCache.isFullyCached(it) }.take(4)
        if (ids.isEmpty() || !warmBusy.compareAndSet(false, true)) return
        App.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try { StreamResolver.warmAhead(ids) } catch (e: Throwable) { /* es solo una preparación */ } finally { warmBusy.set(false) }
        }
    }

    private fun startService() {
        val ctx = App.instance
        ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
    }

    fun cancel(id: String) {
        patch(id) { it.copy(status = Status.CANCELED) }
        runCatching { YoutubeDL.getInstance().destroyProcessById(id) }
    }

    fun retry(id: String) {
        patch(id) { it.copy(status = Status.QUEUED, progress = 0f, error = null) }
        startService()
        pump()
    }

    fun clearFinished() {
        _jobs.update { l -> l.filter { it.status == Status.QUEUED || it.status == Status.RUNNING } }
    }

    private fun patch(id: String, f: (DlJob) -> DlJob) {
        _jobs.update { l -> l.map { if (it.id == id) f(it) else it } }
    }

    /** Freno de la cola cuando YouTube pide verificación anti-bot (listas largas). */
    private val governor = com.bibliotecayt.data.DownloadGovernor()
    private val botRequeues = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val pumpTimer = java.util.concurrent.atomic.AtomicBoolean(false)
    private var lastErrToastAt = 0L
    private var suppressedToasts = 0

    /** Vuelve a mirar la cola cuando termine la espera (una sola vez a la vez). */
    private fun pumpLater(ms: Long) {
        if (!pumpTimer.compareAndSet(false, true)) return
        App.scope.launch { try { delay(ms.coerceIn(250L, 200_000L)) } finally { pumpTimer.set(false) }; pump() }
    }

    @Synchronized
    private fun pump() {
        val running = _jobs.value.count { it.status == Status.RUNNING }
        var slots = governor.maxParallel(App.settings.parallel) - running
        for (j in _jobs.value.filter { it.status == Status.QUEUED }) {
            if (slots <= 0) break
            val wait = governor.waitMs()
            if (wait > 0) { pumpLater(wait); break }
            slots--
            governor.markStart()
            patch(j.id) { it.copy(status = Status.RUNNING, note = null) }
            App.scope.launch { run(j) }
        }
    }

    private suspend fun run(j: DlJob) {
        workingTmpIds.add(j.id)
        val root = App.mediaRoot()
        val tmp = File(root, ".tmp/${j.id}")
        try {
            if (App.settings.wifiOnly && Net.isMetered())
                throw IllegalStateException("\"Solo WiFi\" está activado y no hay WiFi")
            NetPolicy.check(NetFeature.DOWNLOADS)
            App.engine.await()
            tmp.mkdirs()

            val infoFile = infoCache.remove(j.id)?.takeIf { it.isNotBlank() }?.let { txt ->
                File(tmp, "info.json").also { it.writeText(txt) }
            }

            var dlClient: String? = null
            fun request(info: File?): YoutubeDLRequest {
                val req = YoutubeDLRequest(j.url)
                if (info != null) req.addOption("--load-info-json", info.absolutePath)
                req.addOption("--no-playlist")
                req.addOption("--no-mtime")
                req.addOption("--socket-timeout", "20")
                // misma caché, motor JavaScript, complemento y cliente que el reproductor (sin esto YouTube pide verificación anti-bot)
                dlClient = StreamResolver.clientsForTools().firstOrNull()
                StreamResolver.applyToolOptions(req, dlClient)
                req.addOption("-N", "4")
                req.addOption("--retries", App.settings.dlRetries.toString())
                if (App.settings.dlLimitRate != "0") req.addOption("--limit-rate", App.settings.dlLimitRate)
                req.addOption("-o", tmp.absolutePath + "/out.%(ext)s")
                req.addOption("--embed-metadata")
                if (!j.isVideo) {
                    req.addOption("-x")
                    when (j.audioFormat) {
                        "mp3" -> {
                            req.addOption("-f", "bestaudio/best")
                            req.addOption("--audio-format", "mp3")
                            req.addOption("--audio-quality", if (j.audioBitrate == "best") "0" else j.audioBitrate + "K")
                        }
                        "opus" -> {
                            req.addOption("-f", "bestaudio/best")
                            req.addOption("--audio-format", "opus")
                        }
                        else -> {
                            req.addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
                            req.addOption("--audio-format", "m4a")
                        }
                    }
                } else {
                    req.addOption("-f", "bv*+ba/b")
                    val cap = if (j.height > 0) "res:${j.height}," else "res,"
                    req.addOption("-S", cap + "vcodec:h264,acodec:aac")
                    req.addOption("--merge-output-format", "mp4")
                }
                return req
            }

            fun exec(info: File?) {
                var last = -1
                YoutubeDL.getInstance().execute(request(info), j.id) { p, eta, _ ->
                    val pct = p.toInt()
                    if (pct != last) {
                        last = pct
                        patch(j.id) { it.copy(progress = (p / 100f).coerceIn(0f, 1f), etaSec = eta) }
                    }
                }
            }

            val exts = setOf("mp3", "m4a", "opus", "mp4", "mkv", "webm", "ogg", "aac")
            fun canceled() = _jobs.value.firstOrNull { it.id == j.id }?.status == Status.CANCELED

            // Hasta MAX_DL_ATTEMPTS intentos, con esperas progresivas, y solo si el error vale la pena reintentar (red, archivo mal bajado).
            // Entre intentos no se borra la carpeta temporal: yt-dlp retoma lo ya bajado. Se puede cancelar también durante la espera.
            var attempt = 0
            var done: File? = null
            val fast = isFast(j)
            var fastBroken = false
            while (done == null) {
                attempt++
                try {
                    // Método completo (yt-dlp + ffmpeg): convierte, incrusta etiquetas. Es lento en teléfonos modestos.
                    fun ytdlpFile(): File {
                        try {
                            exec(infoFile)
                        } catch (e: Throwable) {
                            if (infoFile == null || canceled()) throw e
                            tmp.listFiles()?.forEach { if (it != infoFile) it.deleteRecursively() }
                            exec(null)
                        }
                        return tmp.listFiles()
                            ?.filter { it.isFile && it.name.startsWith("out.") && it.extension.lowercase() in exts }
                            ?.maxByOrNull { it.length() }
                            ?: error("No se generó el archivo")
                    }
                    val cand: File = if (fast && !fastBroken) {
                        // Vía rápida: el audio original por la misma fuente que el reproductor (y la caché de reproducción si ya estaba).
                        // Si falla se pasa al método completo sin perder el trabajo ya hecho por el usuario.
                        try {
                            directAudio(j, tmp) { canceled() }
                        } catch (e: Throwable) {
                            if (canceled() || e is NetBlocked || looksLikeBotWall(e.message)) throw e
                            fastBroken = true
                            patch(j.id) { it.copy(note = "Probando el método completo…", progress = 0f) }
                            tmp.listFiles()?.forEach { if (it != infoFile) it.deleteRecursively() }
                            try { ytdlpFile() } finally { patch(j.id) { it.copy(note = null) } }
                        }
                    } else try {
                        ytdlpFile()
                    } catch (e: Throwable) {
                        // Plan B (solo audio): si yt-dlp no pudo, se baja el MISMO audio que suena en el reproductor,
                        // por la misma vía que ya funciona (resolver + HTTP), sin yt-dlp ni ffmpeg.
                        if (canceled() || e is NetBlocked || j.isVideo || !Security.isVideoId(j.videoId)) throw e
                        patch(j.id) { it.copy(note = "Probando otra vía de descarga…", progress = 0f) }
                        tmp.listFiles()?.forEach { if (it != infoFile) it.deleteRecursively() }
                        try {
                            directAudio(j, tmp) { canceled() }
                        } catch (e2: Throwable) {
                            if (canceled()) throw e2
                            throw IllegalStateException("yt-dlp: ${downloadErrorSummary(e.message)} · vía directa: ${downloadErrorSummary(e2.message)}", e)
                        } finally { patch(j.id) { it.copy(note = null) } }
                    }
                    if (App.settings.dlValidate) {
                        val v = validateDownload(cand.length(), probeSeconds(cand), j.durationSec)
                        if (!v.ok) { cand.delete(); error(v.reason) }       // un archivo malo nunca llega a la biblioteca
                    }
                    done = cand
                } catch (e: Throwable) {
                    if (looksLikeBotWall(e.message) && !canceled() && e !is NetBlocked) {
                        StreamResolver.toolClientResult(dlClient, false)                 // el próximo intento usa otro cliente
                        val wait = governor.onBotWall()
                        if ((botRequeues.merge(j.id, 1, Int::plus) ?: 1) <= com.bibliotecayt.data.DownloadGovernor.MAX_REQUEUES) throw BotWallRequeue(wait)
                        throw e                                                         // ya se reintentó muchas veces: error real
                    }
                    if (canceled() || e is NetBlocked || attempt >= MAX_DL_ATTEMPTS || !isRetryable(e.message)) throw e
                    val wait = backoffMs(attempt, App.settings.dlBackoff)
                    patch(j.id) { it.copy(note = "Reintentando en ${wait / 1000} s (intento ${attempt + 1} de $MAX_DL_ATTEMPTS)…", progress = 0f) }
                    var waited = 0L
                    while (waited < wait && !canceled()) { delay(500); waited += 500 }
                    patch(j.id) { it.copy(note = null) }
                    if (canceled()) throw e
                }
            }
            val out: File = done ?: error("No se generó el archivo")

            val base = safeName(j.title)
            val size = out.length()
            com.bibliotecayt.data.DataMeter.add("downloads", size)
            // Si la carpeta elegida ya no está disponible (permiso perdido, tarjeta quitada), se guarda en la carpeta de la app
            // en vez de fallar después de haber gastado la descarga.
            val tree = App.settings.downloadDir.let { t ->
                if (t.isBlank() || safUsable(t)) t
                else {
                    val t0 = android.os.SystemClock.elapsedRealtime()
                    if (t0 - safToastAt > 60_000L) { safToastAt = t0; com.bibliotecayt.data.toast("La carpeta de descargas elegida no está disponible: guardé en la carpeta de la app") }
                    ""
                }
            }
            val finalPath: String
            if (tree.isBlank()) {
                val dir = if (j.isVideo) File(root, "Videos") else File(root, "Musica/${safeName(j.artist)}")
                dir.mkdirs()
                var dest = File(dir, "$base.${out.extension}")
                var n = 1
                while (dest.exists()) dest = File(dir, "$base (${n++}).${out.extension}")
                if (!out.renameTo(dest)) { out.copyTo(dest, true); out.delete() }
                finalPath = dest.absolutePath
            } else {
                val subs = if (j.isVideo) listOf("Videos") else listOf("Musica", safeName(j.artist))
                finalPath = SafWriter.copy(Uri.parse(tree), subs, base, out)
                out.delete()
            }

            App.db.dao().insert(
                Track(
                    videoId = j.videoId, title = j.title, artist = j.artist, album = j.album,
                    filePath = finalPath, isVideo = j.isVideo, durationSec = j.durationSec,
                    thumbPath = downloadThumb(j), quality = j.qualityLabel, sizeBytes = size, sourceUrl = j.url,
                    year = j.year, label = j.label, genre = j.genre,
                    trackNo = j.trackNo
                )
            )
            // álbum / año / género que falten se completan aparte, así la descarga siguiente arranca ya
            if (!j.isVideo) Enrich.afterDownload(j.videoId, j.album, j.artist)
            governor.onSuccess()
            botRequeues.remove(j.id)
            patch(j.id) { it.copy(status = Status.DONE, progress = 1f) }
        } catch (e: BotWallRequeue) {
            // no es un fallo: la canción espera su turno y la cola entera se frena un rato
            patch(j.id) { if (it.status == Status.CANCELED) it else it.copy(status = Status.QUEUED, progress = 0f, note = com.bibliotecayt.data.botWallRequeueNote(e.waitMs)) }
            pumpLater(e.waitMs)
        } catch (e: Throwable) {
            val wasCanceled = _jobs.value.firstOrNull { it.id == j.id }?.status == Status.CANCELED
            patch(j.id) {
                if (it.status == Status.CANCELED) it
                else it.copy(status = Status.ERROR, error = (e.message ?: "Error desconocido").trim().takeLast(300))
            }
            // que el fallo no pase en silencio: se avisa qué canción y por qué (el detalle completo está en Descargas)
            // (con listas largas no se avisa canción por canción: máximo un aviso cada 8 s, el resto queda en Descargas)
            if (!wasCanceled) {
                val t = android.os.SystemClock.elapsedRealtime()
                if (t - lastErrToastAt > 8_000L) {
                    val more = if (suppressedToasts > 0) " (y $suppressedToasts más, mirá Descargas)" else ""
                    suppressedToasts = 0; lastErrToastAt = t
                    com.bibliotecayt.data.toast("No se pudo descargar «${j.title}»: ${com.bibliotecayt.data.downloadErrorSummary(e.message)}$more")
                } else suppressedToasts++
            }
        } finally {
            tmp.deleteRecursively()
            workingTmpIds.remove(j.id)
            pump()
            warmQueued()
        }
    }

    /**
     * Descarga directa (vía rápida y Plan B): copia el audio completo desde la misma fuente que usa el reproductor.
     * El archivo queda en el formato original de YouTube (m4a o webm/opus); no se convierte a MP3.
     */
    @OptIn(UnstableApi::class)
    private fun directAudio(j: DlJob, tmp: File, canceled: () -> Boolean): File {
        val raw = File(tmp, "direct.part")
        val spec = Uri.parse("ytstream:${j.videoId}")
        val buf = ByteArray(64 * 1024)
        var total = 0L
        var lastPct = -1
        fun progress(len: Long) {
            if (len <= 0) return
            val pct = (total * 100 / len).toInt()
            if (pct != lastPct) { lastPct = pct; patch(j.id) { it.copy(progress = pct / 100f) } }
        }
        raw.outputStream().buffered().use { o ->
            // lee un pedido ya abierto hasta el final
            fun drain(ds: androidx.media3.datasource.DataSource, len: Long) {
                while (true) {
                    if (canceled()) error("Cancelada")
                    val n = ds.read(buf, 0, buf.size)
                    if (n == C.RESULT_END_OF_INPUT) break
                    o.write(buf, 0, n)
                    total += n
                    progress(len)
                }
            }
            if (MediaCache.isFullyCached(j.videoId)) {
                // ya está entera en la caché de reproducción: se copia sin usar la red
                val ds = MediaCache.streamFactory("downloads").setCacheWriteDataSinkFactory(null).createDataSource()
                try {
                    val len = ds.open(DataSpec(spec))
                    drain(ds, len)
                    if (len > 0 && total < len) error("La descarga quedó cortada")
                } finally { runCatching { ds.close() } }
            } else {
                // Por tramos: un solo pedido largo YouTube lo frena casi a velocidad de reproducción. Si un tramo se corta,
                // se sigue desde el último byte recibido en vez de empezar de nuevo.
                val factory = MediaCache.directFactory("downloads")
                var len = -1L
                var fails = 0
                while (len < 0 || total < len) {
                    if (canceled()) error("Cancelada")
                    val ds = factory.createDataSource()
                    val before = total
                    try {
                        val want = if (len > 0) minOf(DL_CHUNK, len - total) else DL_CHUNK
                        ds.open(DataSpec.Builder().setUri(spec).setPosition(total).setLength(want).build())
                        val range = ds.responseHeaders.entries.firstOrNull { (it.key as String?)?.equals("Content-Range", true) == true }?.value?.firstOrNull()
                        val size = totalLength(range, runCatching { ds.uri?.getQueryParameter("clen") }.getOrNull())
                        if (len > 0 && size > 0 && size != len) throw IllegalStateException("El audio cambió a mitad de la descarga")
                        if (size > 0) len = size
                        drain(ds, len)
                        if (len < 0 && total - before < DL_CHUNK) len = total        // sin largo anunciado: un tramo corto es el último
                        if (total == before) throw java.io.IOException("La descarga quedó cortada")
                        fails = 0
                    } catch (e: java.io.IOException) {
                        if (canceled() || e is NetBlocked || looksLikeBotWall(e.message)) throw e
                        if (total > before) fails = 0
                        if (++fails > DL_CHUNK_RETRIES) throw e
                        Thread.sleep(800L * fails)
                    } finally { runCatching { ds.close() } }
                }
            }
        }
        // el contenedor se reconoce por los primeros bytes (no por el nombre)
        val head = ByteArray(12).also { h -> raw.inputStream().use { it.read(h) } }
        val ext = when {
            head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() && head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte() -> "m4a"
            head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() && head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte() -> "webm"
            else -> error("Formato de audio desconocido")
        }
        val out = File(tmp, "out.$ext")
        if (!raw.renameTo(out)) { raw.copyTo(out, true); raw.delete() }
        return out
    }

    /** Duración real del archivo en segundos (equivalente a ffprobe: el propio Android lee el contenedor). null si no se pudo leer. */
    private fun probeSeconds(f: File): Double? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.absolutePath)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { it / 1000.0 }
        } finally { runCatching { r.release() } }
    }.getOrNull()

    private var safOkUntil = 0L
    private var safToastAt = 0L

    /**
     * ¿Se puede escribir en la carpeta elegida? Con muchas descargas a la vez, consultar al proveedor de documentos (exists/canWrite)
     * a veces falla por demora y daba falsos «carpeta no disponible». Se mira primero el permiso guardado (instantáneo), el resultado
     * bueno se recuerda 60 s y solo se da por perdida si el permiso ya no existe o la carpeta falla dos veces seguidas.
     */
    private fun safUsable(tree: String): Boolean {
        val t = android.os.SystemClock.elapsedRealtime()
        if (t < safOkUntil) return true
        val uri = Uri.parse(tree)
        val granted = runCatching {
            App.instance.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
        }.getOrDefault(false)
        if (!granted) return false
        val ok = (0..1).any { i ->
            if (i > 0) Thread.sleep(400)
            runCatching { DocumentFile.fromTreeUri(App.instance, uri)?.let { it.exists() && it.canWrite() } == true }.getOrDefault(false)
        }
        if (ok) safOkUntil = t + 60_000L
        return ok
    }

    /** Una portada por URL (las canciones de un mismo álbum comparten el archivo): menos espacio. */
    private fun downloadThumb(j: DlJob): String? {
        val u = j.thumbUrl?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            val dir = File(App.instance.filesDir, "thumbs").apply { mkdirs() }
            val f = File(dir, md5(u) + ".jpg")
            if (!f.exists() || f.length() == 0L) {
                if (!Net.download(NetFeature.COVERS, u, f)) return null
                downscaleCover(f, j.squareCover)
            }
            f.absolutePath
        }.getOrNull()
    }
}
