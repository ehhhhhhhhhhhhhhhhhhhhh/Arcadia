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
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.bibliotecayt.App
import com.bibliotecayt.data.DataMeter
import com.bibliotecayt.data.InnerTube
import com.bibliotecayt.data.NetFeature
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.Security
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

    fun usedBytes(): Long = runCatching { cache.cacheSpace }.getOrDefault(0L)

    /** Borra de la caché todas las versiones (calidades) de una canción. */
    fun removeSong(id: String) {
        runCatching { cache.keys.filter { it.startsWith("ytstream:$id") }.forEach { cache.removeResource(it) } }
    }

    fun clear() {
        runCatching { cache.keys.toList().forEach { cache.removeResource(it) } }
    }

    /**
     * Clave de caché: el audio de una misma canción en otra calidad es otro archivo, así que la calidad va en la clave
     * (si no, se mezclarían trozos de dos formatos distintos y el audio saldría corrupto).
     */
    private val cacheKey = CacheKeyFactory { spec ->
        if (spec.uri.scheme == "ytstream") spec.uri.toString() + "#" + NetPolicy.streamQuality()
        else spec.key ?: spec.uri.toString()
    }

    /** Cuenta lo que realmente baja por la red (no lo que sale de la caché) para el medidor de datos. */
    private class MeterListener(private val module: String) : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            if (isNetwork) DataMeter.add(module, bytesTransferred.toLong())
        }
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
    }

    /** ytstream:<id> -> (caché) -> resolver de URL -> HTTP */
    fun streamFactory(module: String = "stream"): CacheDataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(InnerTube.UA_VR).setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000).setReadTimeoutMs(15_000)
            .setTransferListener(MeterListener(module))
        return CacheDataSource.Factory()
            .setCache(cache)
            .setCacheKeyFactory(cacheKey)
            .setUpstreamDataSourceFactory(ResolvingDataSource.Factory(DefaultDataSource.Factory(App.instance, http), StreamResolver))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /** Resuelve la URL y baja los primeros segundos de una canción para que arranque sin esperar. */
    fun prefetch(id: String) {
        if (!Security.isVideoId(id) || !NetPolicy.allowed(NetFeature.PREFETCH) || !NetPolicy.allowed(NetFeature.STREAM)) return
        runCatching {
            val spec = DataSpec.Builder().setUri(Uri.parse("ytstream:$id")).setLength(App.settings.prefetchSeconds * 16_000L).build()   // ≈16 KB por segundo de audio
            StreamResolver.fastOnly { CacheWriter(streamFactory("prefetch").createDataSource(), spec, null, null).cache() }
        }
    }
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
