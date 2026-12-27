package com.bibliotecayt

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.bibliotecayt.data.AppDb
import com.bibliotecayt.data.AppSettings
import com.bibliotecayt.data.Playlists
import com.bibliotecayt.data.Store
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class App : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        instance = this
        com.bibliotecayt.data.CrashLog.install(this)   // lo primero: si algo falla al arrancar, queda anotado
        watchNetworkForUrls()
        freezeOldDefaults()          // ANTES de crear los ajustes: quien ya usaba Arcadia no ve cambiar nada solo
        settings = AppSettings(this)
        com.bibliotecayt.data.DbSafety.backupIfUpgrading(this, packageManager.getPackageInfo(packageName, 0).let { if (android.os.Build.VERSION.SDK_INT >= 28) it.longVersionCode.toInt() else @Suppress("DEPRECATION") it.versionCode })
        db = AppDb.build(this)
        Store.warmUp()   // la biblioteca se carga en segundo plano: las pestañas abren instantáneo
        scope.launch { Playlists.ensureFavorites() }
        if (settings.egg) com.bibliotecayt.data.Egg.schedule(this)

        scope.launch {
            try {
                YoutubeDL.getInstance().init(this@App)
                FFmpeg.getInstance().init(this@App)
                engine.complete(Unit)
                com.bibliotecayt.player.StreamResolver.prewarmEngine()
                com.bibliotecayt.player.YtClientTuner.scheduleAuto()
            } catch (e: Throwable) {
                engine.completeExceptionally(e)
                return@launch
            }
            // Año, género y álbum que falten: se completan solos, de a poco y sin molestar (ver Enrich.autoFill)
            launch {
                delay(45_000)
                // no una sola vez al abrir: sigue de a poco mientras la app esté viva hasta completar toda la biblioteca
                while (true) {
                    val n = runCatching { com.bibliotecayt.data.Enrich.autoFill() }.getOrDefault(0)
                    delay(if (n > 0) 90_000L else 15 * 60_000L)
                }
            }
            if (settings.autoUpdate) {
                val last = settings.lastUpdateMs.toLongOrNull() ?: 0L
                if (System.currentTimeMillis() - last > 24L * 3600_000L) {
                    delay(20_000)
                    // Solo si el modo de consumo lo permite (en Ahorro y Ultra ahorro no se actualiza solo).
                    if (com.bibliotecayt.data.NetPolicy.allowed(com.bibliotecayt.data.NetFeature.UPDATES)) {
                        val r = runCatching { com.bibliotecayt.download.YtDlpUpdater.update() }.getOrNull()
                        if (r != null && r !is com.bibliotecayt.download.YtDlpUpdater.Result.Failed) settings.lastUpdateMs = System.currentTimeMillis().toString()
                    }
                }
            }
        }
    }

    /** Valores de fábrica de 6.2 solo para instalaciones nuevas (ver data/DefaultsLogic.kt). */
    private fun freezeOldDefaults() {
        val sp = getSharedPreferences("settings", MODE_PRIVATE)
        val existing = sp.all.isNotEmpty() || databaseList().isNotEmpty()
        val todo = com.bibliotecayt.data.defaultsToFreeze(existing, sp.all.keys, sp.getInt("defaults_ver", 0))
        val e = sp.edit()
        for ((k, v) in todo) when (v) {
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            else -> e.putString(k, v as String)
        }
        if (existing && !sp.contains("onb_done")) e.putBoolean("onb_done", true)   // el asistente es solo para instalaciones nuevas
        e.putInt("defaults_ver", com.bibliotecayt.data.DEFAULTS_VERSION).apply()
    }

    /** Caché de imágenes: poca RAM, disco acotado, sin recargar portadas ya vistas. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(com.bibliotecayt.data.SizedUrlMapper()) }
        .okHttpClient { okhttp3.OkHttpClient.Builder().addInterceptor(com.bibliotecayt.data.NetImageInterceptor()).build() }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.12).build() }
        .diskCache { DiskCache.Builder().directory(File(cacheDir, "img")).maxSizeBytes(48L * 1024 * 1024).build() }
        .crossfade(false)
        .allowRgb565(true)          // mitad de memoria por portada
        .respectCacheHeaders(false) // las miniaturas de YouTube se guardan siempre
        .build()

    /**
     * Las URL de audio van atadas a la IP. Si la red cambia (Wi-Fi ↔ datos) se descartan, para no pedirle al reproductor una URL
     * que va a dar 403. Es una sola devolución de llamada liviana; la primera conexión (el estado inicial) se ignora.
     */
    private fun watchNetworkForUrls() {
        runCatching {
            val cm = getSystemService(android.net.ConnectivityManager::class.java) ?: return
            var last: android.net.Network? = null
            com.bibliotecayt.data.Connectivity.refresh()
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onLost(network: android.net.Network) { com.bibliotecayt.data.Connectivity.refresh() }
                override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) { com.bibliotecayt.data.Connectivity.refresh() }
                override fun onAvailable(network: android.net.Network) {
                    com.bibliotecayt.data.Connectivity.refresh()
                    val prev = last; last = network
                    if (prev != null && prev != network) com.bibliotecayt.player.StreamResolver.onNetworkChanged()
                }
            })
        }
    }

    companion object {
        lateinit var instance: App
            private set
        lateinit var settings: AppSettings
            private set
        lateinit var db: AppDb
            private set
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + com.bibliotecayt.data.CrashLog.handler)
        val engine = CompletableDeferred<Unit>()

        fun mediaRoot(): File = instance.getExternalFilesDir(null) ?: instance.filesDir
    }
}
