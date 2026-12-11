package com.bibliotecayt.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.bibliotecayt.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Portadas: cambiarla por una imagen de la galería, guardarla en la galería y guardar imágenes generadas. */
object Covers {
    /** Usa [src] (imagen elegida en la galería) como portada de la canción descargada. La portada anterior queda guardada para poder recuperarla. */
    suspend fun setFromUri(t: Track, src: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(App.instance.filesDir, "thumbs").apply { mkdirs() }
            val f = File(dir, "custom_${t.id}_${System.currentTimeMillis()}.jpg")
            App.instance.contentResolver.openInputStream(src)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            downscaleCover(f, true, 800)
            if (App.settings.coverAutoBorders) autoClean(f)
            applyFile(listOf(t), f.absolutePath)
            true
        }.getOrDefault(false)
    }

    /** Si el archivo [f] tiene bordes lisos (barras, marcos), los saca y lo deja cuadrado. No hace nada si no encuentra bordes claros. */
    fun autoClean(f: File) {
        runCatching {
            val bmp = BitmapFactory.decodeFile(f.path) ?: return
            val (px, w, h) = pixelsOf(bmp, 400)
            val r = scaleRect(detectBorders(px, w, h), w, h, bmp.width, bmp.height)
            if (r.isFull(bmp.width, bmp.height)) return
            val out = render(bmp, squareWithin(r), CoverAdjust())
            f.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        }
    }

    /** Copia chica de [bmp] (lado mayor ≤ [max]) como píxeles ARGB, para analizar sin gastar memoria: devuelve (píxeles, ancho, alto). */
    fun pixelsOf(bmp: Bitmap, max: Int = 400): Triple<IntArray, Int, Int> {
        val k = maxOf(bmp.width, bmp.height).toFloat() / max
        val small = if (k > 1f) Bitmap.createScaledBitmap(bmp, maxOf(1, (bmp.width / k).toInt()), maxOf(1, (bmp.height / k).toInt()), true) else bmp
        val px = IntArray(small.width * small.height)
        small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
        val res = Triple(px, small.width, small.height)
        if (small !== bmp) small.recycle()
        return res
    }

    /** Recorta [crop] de [src] y aplica los ajustes: devuelve una portada cuadrada de hasta [max] px (nunca se agranda). */
    fun render(src: Bitmap, crop: CropRect, adj: CoverAdjust, max: Int = 800): Bitmap {
        val l = crop.left.coerceIn(0, src.width - 1)
        val t = crop.top.coerceIn(0, src.height - 1)
        val r = crop.right.coerceIn(l + 1, src.width)
        val b = crop.bottom.coerceIn(t + 1, src.height)
        val side = coverOutputSide(minOf(r - l, b - t), max).coerceAtLeast(1)
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (!adj.isIdentity) paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(coverColorMatrix(adj)))
        Canvas(out).drawBitmap(src, Rect(l, t, r, b), Rect(0, 0, side, side), paint)
        return out
    }

    /** Guarda [bmp] como portada nueva de [tracks] (una canción o todo un álbum). Devuelve cuántas canciones cambiaron. */
    suspend fun saveEdited(tracks: List<Track>, bmp: Bitmap): Int = withContext(Dispatchers.IO) {
        runCatching {
            if (tracks.isEmpty()) return@runCatching 0
            val dir = File(App.instance.filesDir, "thumbs").apply { mkdirs() }
            val f = File(dir, "custom_${tracks.first().id}_${System.currentTimeMillis()}.jpg")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            applyFile(tracks, f.absolutePath)
            tracks.size
        }.getOrDefault(0)
    }

    /** Vuelve a la portada original de cada canción de [tracks] que tenga una guardada. Devuelve cuántas se restauraron. */
    suspend fun restoreOriginal(tracks: List<Track>): Int = withContext(Dispatchers.IO) {
        runCatching {
            val dao = App.db.dao()
            var n = 0
            for (t in tracks) {
                val orig = t.thumbOrig ?: continue
                val old = t.thumbPath
                dao.restoreThumb(t.id)
                if (t.videoId.isNotBlank()) dao.mirrorSongThumb(t.videoId, "file://$orig")
                n++
                if (old != null) dropIfUnused(old)
            }
            n
        }.getOrDefault(0)
    }

    /** Pone el archivo [path] como portada de [tracks]; la portada que tenían queda como "original" (se puede recuperar). */
    private suspend fun applyFile(tracks: List<Track>, path: String) {
        val dao = App.db.dao()
        for (t in tracks) {
            val old = t.thumbPath
            dao.setThumbKeepOrig(t.id, path)
            if (t.videoId.isNotBlank()) dao.mirrorSongThumb(t.videoId, "file://$path")
            if (old != null && old != path) dropIfUnused(old)
        }
    }

    /** Borra una portada que hizo el usuario (custom_*) solo si ninguna canción la usa ni la guarda como original. */
    private suspend fun dropIfUnused(path: String) {
        val f = File(path)
        if (!f.name.startsWith("custom_") || f.parentFile?.name != "thumbs") return
        val dao = App.db.dao()
        if (dao.countThumb(path) == 0 && dao.countThumbOrig(path) == 0) f.delete()
    }

    /** Carga la imagen de una portada (ruta local, file:// o https://). */
    suspend fun load(model: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (model.isNullOrBlank()) return@withContext null
        runCatching {
            if (model.startsWith("http")) {
                val r = Net.fetch(NetFeature.IMAGES, Security.cleanUrl(model) ?: return@runCatching null, connectMs = 10_000, readMs = 10_000)
                if (!r.ok) null else BitmapFactory.decodeByteArray(r.bytes, 0, r.bytes.size)
            } else BitmapFactory.decodeFile(model.removePrefix("file://"))
        }.getOrNull()
    }

    /** Guarda una imagen en la galería (Imágenes/Arcadia). Devuelve su Uri o null si falló. */
    fun saveBitmap(ctx: Context, bmp: Bitmap, name: String): Uri? = runCatching {
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Arcadia")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return@runCatching null
        ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        if (Build.VERSION.SDK_INT >= 29) {
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            ctx.contentResolver.update(uri, done, null, null)
        }
        uri
    }.getOrNull()

    suspend fun saveCoverToGallery(model: String?, name: String): Boolean = withContext(Dispatchers.IO) {
        val bmp = load(model) ?: return@withContext false
        saveBitmap(App.instance, bmp, safeName(name).ifBlank { "portada" } + "_" + System.currentTimeMillis()) != null
    }
}
