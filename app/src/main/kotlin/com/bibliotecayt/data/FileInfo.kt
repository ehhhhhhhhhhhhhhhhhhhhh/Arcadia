package com.bibliotecayt.data

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.documentfile.provider.DocumentFile
import com.bibliotecayt.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Datos técnicos del archivo de audio (se leen del archivo cuando abrís la hoja de información). */
data class FileDetails(
    val durationSec: Long,
    val bitrate: String,
    val sampleRate: String,
    val bitDepth: String,
    val format: String,
    val codec: String,
    val channels: String,
    val sizeBytes: Long,
    val modifiedAt: Long
)

object FileInfo {
    private fun codecName(mime: String?, ext: String): String = when {
        mime == null -> ext.uppercase()
        mime.contains("mp4a") || mime.contains("aac") -> "AAC"
        mime.contains("mpeg") -> "MP3"
        mime.contains("opus") -> "Opus"
        mime.contains("vorbis") -> "Vorbis"
        mime.contains("flac") -> "FLAC"
        mime.contains("raw") || mime.contains("wav") -> "PCM"
        mime.contains("alac") -> "ALAC"
        mime.contains("amr") -> "AMR"
        else -> mime.removePrefix("audio/")
    }

    suspend fun read(t: Track): FileDetails = withContext(Dispatchers.IO) {
        val ctx = App.instance
        val uri = uriOf(t.filePath)
        val ext = (if (t.filePath.startsWith("content://")) (DocumentFile.fromSingleUri(ctx, uri)?.name ?: "") else File(t.filePath).name)
            .substringAfterLast('.', "").lowercase()
        var mime: String? = null
        var rate = 0
        var ch = 0
        var br = 0
        var depth = 0
        var dur = t.durationSec
        runCatching {
            val ex = MediaExtractor()
            try {
                ex.setDataSource(ctx, uri, null)
                for (i in 0 until ex.trackCount) {
                    val f = ex.getTrackFormat(i)
                    val m = f.getString(MediaFormat.KEY_MIME) ?: continue
                    if (!m.startsWith("audio/")) continue
                    mime = m
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (f.containsKey(MediaFormat.KEY_BIT_RATE)) br = f.getInteger(MediaFormat.KEY_BIT_RATE)
                    if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        depth = when (f.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                            android.media.AudioFormat.ENCODING_PCM_8BIT -> 8
                            android.media.AudioFormat.ENCODING_PCM_16BIT -> 16
                            android.media.AudioFormat.ENCODING_PCM_FLOAT -> 32
                            else -> 0
                        }
                    }
                    if (f.containsKey(MediaFormat.KEY_DURATION)) dur = f.getLong(MediaFormat.KEY_DURATION) / 1_000_000L
                    break
                }
            } finally { ex.release() }
        }
        runCatching {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, uri)
                if (br <= 0) br = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
                if (Build.VERSION.SDK_INT >= 31) {
                    if (rate <= 0) rate = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull() ?: 0
                    if (depth <= 0) depth = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull() ?: 0
                }
                val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                if (d != null && d > 0) dur = d / 1000
            } finally { r.release() }
        }
        val size = if (t.sizeBytes > 0) t.sizeBytes else runCatching { File(t.filePath).length() }.getOrDefault(0L)
        if (br <= 0 && dur > 0 && size > 0) br = (size * 8 / dur).toInt()
        val modified = runCatching {
            if (t.filePath.startsWith("content://")) DocumentFile.fromSingleUri(ctx, uri)?.lastModified() ?: 0L
            else File(t.filePath).lastModified()
        }.getOrDefault(0L)
        val lossy = mime?.let { it.contains("mp4a") || it.contains("mpeg") || it.contains("opus") || it.contains("vorbis") || it.contains("aac") } ?: false
        FileDetails(
            durationSec = dur,
            bitrate = if (br > 0) "${br / 1000} kbps" else "—",
            sampleRate = if (rate > 0) "%,d Hz".format(rate).replace(',', '.') else "—",
            bitDepth = if (depth > 0) "$depth bits" else if (lossy) "No aplica (formato con compresión)" else "—",
            format = if (ext.isNotBlank()) ext.uppercase() else "—",
            codec = codecName(mime, ext),
            channels = when (ch) { 0 -> "—"; 1 -> "Mono"; 2 -> "Estéreo"; else -> "$ch canales" },
            sizeBytes = size,
            modifiedAt = modified
        )
    }
}
