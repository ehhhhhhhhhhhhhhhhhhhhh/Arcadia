package com.bibliotecayt.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import com.bibliotecayt.App
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

fun safeName(s: String): String = Security.fileName(s)

private val noise = Regex(
    "\\s*[\\(\\[][^\\)\\]]*(official|lyric|video|audio|visuali[sz]er|hd|4k|remaster)[^\\)\\]]*[\\)\\]]",
    RegexOption.IGNORE_CASE
)

fun cleanMeta(title: String, uploader: String?): Pair<String, String> {
    val t = title.trim()
    val up = (uploader ?: "Desconocido").removeSuffix(" - Topic").trim()
    val parts = t.split(" - ", limit = 2)
    return if (parts.size == 2 && parts[0].length in 1..60 && parts[1].isNotBlank())
        parts[1].replace(noise, "").trim() to parts[0].trim()
    else t.replace(noise, "").trim() to up
}

fun fmtDuration(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun fmtSize(b: Long): String = when {
    b >= 1_073_741_824L -> "%.2f GB".format(b / 1_073_741_824.0)
    b >= 1_048_576L -> "%.1f MB".format(b / 1_048_576.0)
    else -> "${b / 1024} KB"
}

fun extractUrl(text: String?): String? = text?.let { Regex("https?://\\S+").find(it)?.value }
fun videoIdOf(url: String): String? =
    Regex("(?:v=|youtu\\.be/|shorts/|live/|embed/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)

/** Los archivos pueden estar en la carpeta de la app (ruta) o en una carpeta elegida (content://). */
fun uriOf(path: String): Uri = if (path.startsWith("content://")) Uri.parse(path) else Uri.fromFile(File(path))

fun md5(s: String): String = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

fun toast(msg: String) {
    Handler(Looper.getMainLooper()).post { Toast.makeText(App.instance, com.bibliotecayt.ui.v(msg), Toast.LENGTH_SHORT).show() }
}

/** Portada a ~400 px, JPEG liviano (cada una pesa ~20 KB). Si [square], recorta el cuadrado central. */
fun downscaleCover(f: File, square: Boolean, max: Int = 400) {
    runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var sample = 1
        while (o.outWidth / (sample * 2) >= max) sample *= 2
        var bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return
        if (square && bmp.width > bmp.height) {
            val side = bmp.height
            bmp = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, 0, side, side)
        }
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
    }
}

object Library {
    /** Borra una canción descargada. Si estaba sonando, el reproductor pasa solo a la siguiente (no se cuelga ni se cierra). */
    suspend fun delete(t: Track) = deleteAll(listOf(t))

    suspend fun deleteAll(ts: List<Track>) {
        if (ts.isEmpty()) return
        // 1) fuera de la cola ANTES de tocar el archivo: ExoPlayer salta a la siguiente canción por su cuenta
        withContext(Dispatchers.Main) {
            PlayerController.removeSongs(ts.map { trackKey(it) }.toSet(), ts.map { it.id.toString() }.toSet())
        }
        withContext(Dispatchers.IO) {
            val dao = App.db.dao()
            for (t in ts) {
                runCatching {
                    if (t.filePath.startsWith("content://")) {
                        // los archivos importados "en su lugar" NO se borran del celular: solo se quitan de la biblioteca
                        if (t.sourceUrl.isNotBlank()) runCatching { DocumentFile.fromSingleUri(App.instance, Uri.parse(t.filePath))?.delete() }
                    } else {
                        val f = File(t.filePath)
                        f.delete()
                        f.parentFile?.takeIf { it.parentFile?.name == "Musica" && it.listFiles().isNullOrEmpty() }?.delete()
                    }
                    dao.delete(t)
                    t.thumbPath?.let { if (dao.countThumb(it) == 0) File(it).delete() }
                }
            }
        }
    }

    /** "Quitar de la biblioteca": borra el archivo (si lo hay) y la saca de TODAS las listas. */
    suspend fun removeEverywhere(songs: List<LibSong>) {
        if (songs.isEmpty()) return
        val tracks = songs.mapNotNull { it.track }
        val vids = songs.map { it.videoId }
        if (tracks.isEmpty()) {
            withContext(Dispatchers.Main) { PlayerController.removeSongs(vids.toSet(), emptySet()) }
        } else deleteAll(tracks)
        withContext(Dispatchers.IO) {
            val dao = App.db.dao()
            vids.chunked(500).forEach { dao.removeSongsEverywhere(it) }
        }
    }
}
