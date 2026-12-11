package com.bibliotecayt.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import coil.imageLoader
import coil.request.ImageRequest
import com.bibliotecayt.App
import com.bibliotecayt.data.CoverPalette
import com.bibliotecayt.data.CoverTones
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Colores de las portadas para el fondo del reproductor, calculados de antemano.
 *
 * - Una miniatura de 64 px pasa por Coil (así usa su caché y el modo de consumo; antes se bajaba la portada completa
 *   de nuevo en cada cambio de canción).
 * - El resultado se guarda en memoria y en disco (6 números por portada): la segunda vez no se lee ninguna imagen.
 * - [preload] se llama apenas empieza una canción y para la siguiente, así al abrir el reproductor o pasar de tema el
 *   color ya está y el fondo no parpadea.
 */
object CoverTonesStore {
    private val mem = LruCache<String, CoverTones>(200)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private const val MAX_SAVED = 400

    private val prefs get() = App.instance.getSharedPreferences("covertones", Context.MODE_PRIVATE)
    private fun key(model: String) = Integer.toHexString(model.hashCode()) + "_" + model.length

    /** Lo que haya guardado, sin esperar ni leer imágenes. */
    fun peek(model: String?): CoverTones? {
        if (model.isNullOrBlank()) return null
        mem.get(model)?.let { return it }
        val saved = CoverTones.decode(runCatching { prefs.getString(key(model), null) }.getOrNull())
        if (saved != null) mem.put(model, saved)
        return saved
    }

    /** Los colores de la portada; si no están, se calculan (una sola vez por portada). */
    suspend fun get(model: String?): CoverTones? {
        if (model.isNullOrBlank()) return null
        peek(model)?.let { return it }
        val bmp = loadSmall(model) ?: return null
        val tones = withContext(Dispatchers.Default) { analyze(bmp) }
        mem.put(model, tones)
        runCatching {
            val p = prefs
            val e = p.edit()
            if (p.all.size > MAX_SAVED) e.clear()               // tope simple: son 6 números por portada, se recalculan solos
            e.putString(key(model), tones.encode()).apply()
        }
        return tones
    }

    /** Calcula en segundo plano (no hace nada si ya está o si ya se está calculando). */
    fun preload(model: String?) {
        if (model.isNullOrBlank() || peek(model) != null || !inFlight.add(model)) return
        App.scope.launch(Dispatchers.IO) {
            try { get(model) } finally { inFlight.remove(model) }
        }
    }

    private suspend fun loadSmall(model: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val ctx = App.instance
            val req = ImageRequest.Builder(ctx).data(model).size(64).allowHardware(false).build()
            (ctx.imageLoader.execute(req).drawable as? BitmapDrawable)?.bitmap
        }.getOrNull()
    }

    private fun analyze(bmp: Bitmap): CoverTones {
        val n = 32
        val small = Bitmap.createScaledBitmap(bmp, n, n, true)
        val px = IntArray(n * n)
        small.getPixels(px, 0, n, 0, 0, n, n)
        return CoverPalette.analyze(px, n, n)
    }
}
