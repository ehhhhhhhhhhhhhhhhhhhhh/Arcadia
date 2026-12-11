package com.bibliotecayt.data

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.documentfile.provider.DocumentFile
import com.bibliotecayt.App
import kotlinx.coroutines.launch
import java.io.File

/**
 * Importa canciones que ya tenés en el celular a la biblioteca.
 *  - move = false: se usan EN SU LUGAR (no se copian ni se mueven; si las borrás de la carpeta desaparecen de la app)
 *  - move = true : se mueven a la carpeta de la app (se copian y se borra el original)
 */
object LocalImport {
    var running by mutableStateOf(false); private set
    var progress by mutableStateOf(""); private set

    private val exts = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma", "mka")

    private fun walk(dir: DocumentFile, out: MutableList<DocumentFile>) {
        for (f in dir.listFiles()) {
            if (f.isDirectory) walk(f, out)
            else if ((f.name ?: "").substringAfterLast('.', "").lowercase() in exts) out.add(f)
        }
    }

    fun start(tree: Uri, move: Boolean) {
        if (running) return
        running = true
        progress = "Buscando canciones…"
        App.scope.launch {
            var added = 0
            try {
                val ctx = App.instance
                val root = DocumentFile.fromTreeUri(ctx, tree) ?: error("Carpeta no disponible")
                val files = ArrayList<DocumentFile>()
                walk(root, files)
                val dao = App.db.dao()
                files.forEachIndexed { i, f ->
                    progress = "Importando ${i + 1} de ${files.size}…"
                    runCatching {
                        val path = f.uri.toString()
                        if (dao.countPath(path) > 0) return@runCatching
                        val mmr = MediaMetadataRetriever()
                        var title: String? = null; var artist: String? = null; var album: String? = null
                        var dur = 0L; var pic: ByteArray? = null
                        try {
                            mmr.setDataSource(ctx, f.uri)
                            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                            artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                                ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                            album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                            dur = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000
                            pic = mmr.embeddedPicture
                        } finally { mmr.release() }

                        val fname = f.name ?: "audio"
                        val ext = fname.substringAfterLast('.', "mp3")
                        val cleanTitle = title?.takeIf { it.isNotBlank() } ?: fname.substringBeforeLast('.')
                        val cleanArtist = artist?.takeIf { it.isNotBlank() } ?: "Desconocido"

                        var thumb: String? = null
                        if (pic != null) {
                            val tf = File(File(ctx.filesDir, "thumbs").apply { mkdirs() }, md5(path) + ".jpg")
                            tf.writeBytes(pic)
                            downscaleCover(tf, true)
                            thumb = tf.absolutePath
                        }
                        var finalPath = path
                        if (move) {
                            val dir = File(App.mediaRoot(), "Musica/${safeName(cleanArtist)}").apply { mkdirs() }
                            var dest = File(dir, safeName(cleanTitle) + "." + ext)
                            var n = 1
                            while (dest.exists()) dest = File(dir, safeName(cleanTitle) + " (${n++})." + ext)
                            ctx.contentResolver.openInputStream(f.uri)!!.use { i2 -> dest.outputStream().use { o -> i2.copyTo(o) } }
                            f.delete()
                            finalPath = dest.absolutePath
                        }
                        dao.insert(
                            Track(
                                videoId = "loc_" + md5(path), title = cleanTitle, artist = cleanArtist,
                                album = album?.takeIf { it.isNotBlank() }, filePath = finalPath, isVideo = false,
                                durationSec = dur, thumbPath = thumb, quality = ext.uppercase(), sizeBytes = f.length(), sourceUrl = ""
                            )
                        )
                        dao.putMark(ImportMark("loc_" + md5(path), if (move) "carpeta (movida)" else "carpeta", System.currentTimeMillis()))
                        added++
                    }
                }
                progress = "Listo: $added canciones importadas"
            } catch (e: Throwable) {
                progress = "No se pudo importar: " + (e.message ?: "error").take(80)
            } finally {
                running = false
            }
        }
    }

    fun clearMessage() { if (!running) progress = "" }
}
