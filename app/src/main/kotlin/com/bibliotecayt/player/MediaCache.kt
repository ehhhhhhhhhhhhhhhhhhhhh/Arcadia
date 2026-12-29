package com.bibliotecayt.player

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.bibliotecayt.App
import com.bibliotecayt.data.DataMeter
import com.bibliotecayt.data.InnerTube
import com.bibliotecayt.data.NetFeature
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.Security
import com.bibliotecayt.data.mediaCacheKey
import com.bibliotecayt.data.isComplete
import com.bibliotecayt.data.isAudioContentType
import com.bibliotecayt.data.looksLikeNonMedia
import com.bibliotecayt.data.playMetrics
import java.io.File

/**
 * Caché de audio del streaming (LRU, tope en Ajustes → Streaming y caché).
 * Lo que ya escuchaste se reproduce sin red ni resolución de URL; lo precargado arranca al instante.
 */
@OptIn(UnstableApi::class)
object MediaCache {

    val cache: SimpleCache by lazy {
        val dir = File(App.instance.cacheDir, "media").apply { mkdirs() }
        SimpleCache(dir, LeastRecentlyUsedCacheEvictor(App.settings.cacheMb * 1024L * 1024L), StandaloneDatabaseProvider(App.instance))
    }

    /** Quita lo guardado que no es audio (listas HLS o páginas que versiones anteriores tomaron por la canción). Llamar fuera del hilo principal. */
    fun sweepNonMedia() {
        runCatching {
            for (key in cache.keys.toList()) {
                if (!key.startsWith("ytstream:")) continue
                runCatching {
                    val first = cache.getCachedSpans(key).firstOrNull { it.position == 0L }?.file ?: return@runCatching
                    val head = ByteArray(64)
                    val n = first.inputStream().use { it.read(head) }
                    if (n > 0 && looksLikeNonMedia(head.copyOf(n))) cache.removeResource(key)
                }
            }
        }
    }

    fun usedBytes(): Long = runCatching { cache.cacheSpace }.getOrDefault(0L)

    /** Borra de la caché todas las versiones (calidades) de una canción. */
    fun removeSong(id: String) {
        runCatching { cache.keys.filter { it.startsWith("ytstream:$id") }.forEach { cache.removeResource(it) } }
    }

    /** Lo que hay guardado de una canción: largo real (si se conoce) y bytes seguidos desde el principio. */
    data class CachedState(val contentLength: Long, val cachedFromStart: Long) {
        val complete: Boolean get() = isComplete(contentLength, cachedFromStart)
    }

    fun state(id: String): CachedState = runCatching {
        val key = mediaCacheKey(id, NetPolicy.streamQuality())
        val len = ContentMetadata.getContentLength(cache.getContentMetadata(key))
        val c = cache.getCachedLength(key, 0L, if (len > 0) len else Long.MAX_VALUE / 4)
        CachedState(len, c.coerceAtLeast(0L))
    }.getOrDefault(CachedState(-1L, 0L))

    /** Solo es «completa» si lo guardado cubre el largo real: un tramo parcial jamás se toma por la canción entera. */
    fun isFullyCached(id: String): Boolean = state(id).complete

    fun clear() {
        runCatching { cache.keys.toList().forEach { cache.removeResource(it) } }
    }

    /**
     * Clave de caché: el audio de una misma canción en otra calidad es otro archivo, así que la calidad va en la clave
     * (si no, se mezclarían trozos de dos formatos distintos y el audio saldría corrupto).
     */
    private val cacheKey = CacheKeyFactory { spec ->
        if (spec.uri.scheme == "ytstream") mediaCacheKey(spec.uri.schemeSpecificPart.trim('/'), NetPolicy.streamQuality())
        else spec.key ?: spec.uri.toString()
    }

    /** Cuenta lo que realmente baja por la red (no lo que sale de la caché) para el medidor de datos. */
    private class MeterListener(private val module: String) : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            if (isNetwork) { DataMeter.add(module, bytesTransferred.toLong()); playMetrics.addNet(module, bytesTransferred.toLong()) }
        }
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
    }

    private fun audioOnly(http: DataSource.Factory) = DataSource.Factory { AudioOnlyDataSource(http.createDataSource()) }

    /** ytstream:<id> -> (caché) -> resolver de URL -> HTTP */
    fun streamFactory(module: String = "stream"): CacheDataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(InnerTube.UA_VR).setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000).setReadTimeoutMs(15_000)
            .setTransferListener(MeterListener(module))
        return CacheDataSource.Factory()
            .setCache(cache)
            .setCacheKeyFactory(cacheKey)
            .setUpstreamDataSourceFactory(ResolvingDataSource.Factory(DefaultDataSource.Factory(App.instance, audioOnly(http)), StreamResolver))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .setEventListener(object : CacheDataSource.EventListener {
                override fun onCachedBytesRead(cacheSizeBytes: Long, cachedBytesRead: Long) { playMetrics.addCacheRead(cachedBytesRead) }
                override fun onCacheIgnored(reason: Int) {}
            })
    }

    /** ytstream:<id> -> resolver de URL -> HTTP, SIN caché: para guardar una canción entera (descarga) sin llenar la caché del streaming. */
    fun directFactory(module: String = "downloads"): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(InnerTube.UA_VR).setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000).setReadTimeoutMs(20_000)
            .setTransferListener(MeterListener(module))
        return ResolvingDataSource.Factory(DefaultDataSource.Factory(App.instance, audioOnly(http)), StreamResolver)
    }

    /** La precarga la lleva [Prefetcher] (una cola, prioridades, cancelación y verificación); esto se conserva por compatibilidad. */
    fun prefetch(id: String) {
        Prefetcher.request(id, App.settings.prefetchMode == "full", App.settings.prefetchSeconds)
    }
}

/** No deja pasar (ni guardar en la caché) una respuesta que no sea audio: lista HLS/DASH, página de error, etc. */
@OptIn(UnstableApi::class)
private class AudioOnlyDataSource(private val inner: DataSource) : DataSource {
    override fun addTransferListener(l: TransferListener) = inner.addTransferListener(l)

    override fun open(dataSpec: DataSpec): Long {
        val length = inner.open(dataSpec)
        val type = inner.responseHeaders.entries.firstOrNull { (it.key as String?)?.equals("Content-Type", true) == true }?.value?.firstOrNull()
        if (!isAudioContentType(type)) {
            runCatching { inner.close() }
            throw java.io.IOException("La URL de audio no es audio ($type)")
        }
        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = inner.read(buffer, offset, length)
    override fun getUri(): Uri? = inner.uri
    override fun getResponseHeaders(): Map<String, List<String>> = inner.responseHeaders
    override fun close() = inner.close()
}

/** Usa la caché solo para el streaming; los archivos locales se leen directo (sin duplicar espacio). */
@OptIn(UnstableApi::class)
class RouterDataSource(private val streaming: DataSource, private val plain: DataSource) : DataSource {
    private var active: DataSource = plain

    override fun addTransferListener(l: TransferListener) {
        streaming.addTransferListener(l); plain.addTransferListener(l)
    }

    override fun open(dataSpec: DataSpec): Long {
        active = if (dataSpec.uri.scheme == "ytstream") streaming else plain
        return active.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = active.read(buffer, offset, length)
    override fun getUri(): Uri? = active.uri
    override fun getResponseHeaders(): Map<String, List<String>> = active.responseHeaders
    override fun close() = active.close()
}
