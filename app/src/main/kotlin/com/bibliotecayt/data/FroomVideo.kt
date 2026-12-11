package com.bibliotecayt.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * Arma el MP4 vertical (9:16) de Arcadia Froom con los carteles: cada uno se queda unos segundos y se funde con el siguiente
 * (o corta directo si se pidió reducir el movimiento). Usa el codificador H.264 del celular y no lleva audio.
 * Para no gastar batería de más: cada cartel se convierte a color de video UNA vez y los cuadros quietos solo se copian.
 */
object FroomVideo {
    private const val MIME = "video/avc"
    private const val SEC_PER_CARD = 4f
    private const val FADE_SEC = 0.5f

    /** Planos de color de un cartel ya en formato de video (Y completo, U y V a la mitad en cada eje). */
    private class Yuv(val y: ByteArray, val u: ByteArray, val v: ByteArray)

    private fun toYuv(bmp: Bitmap, w: Int, h: Int): Yuv {
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val y = ByteArray(w * h)
        for (i in px.indices) y[i] = ((rgbToYuv(px[i]) shr 16) and 0xFF).toByte()
        val cw = w / 2; val ch = h / 2
        val u = ByteArray(cw * ch); val v = ByteArray(cw * ch)
        for (cy in 0 until ch) for (cx in 0 until cw) {
            val a = px[(cy * 2) * w + cx * 2]; val b = px[(cy * 2) * w + cx * 2 + 1]
            val c = px[(cy * 2 + 1) * w + cx * 2]; val d = px[(cy * 2 + 1) * w + cx * 2 + 1]
            fun avg(sh: Int) = (((a shr sh) and 0xFF) + ((b shr sh) and 0xFF) + ((c shr sh) and 0xFF) + ((d shr sh) and 0xFF)) / 4
            val yuv = rgbToYuv((0xFF shl 24) or (avg(16) shl 16) or (avg(8) shl 8) or avg(0))
            u[cy * cw + cx] = ((yuv shr 8) and 0xFF).toByte()
            v[cy * cw + cx] = (yuv and 0xFF).toByte()
        }
        return Yuv(y, u, v)
    }

    private fun blend(a: ByteArray, b: ByteArray, m: Float, out: ByteArray) {
        val k = (m * 256).toInt().coerceIn(0, 256)
        for (i in out.indices) out[i] = (((a[i].toInt() and 0xFF) * (256 - k) + (b[i].toInt() and 0xFF) * k) shr 8).toByte()
    }

    /** Copia un plano (ancho [pw] × alto [ph]) al buffer del codificador respetando sus saltos de fila y de píxel. */
    private fun putPlane(buf: ByteBuffer, rowStride: Int, pixStride: Int, src: ByteArray, pw: Int, ph: Int) {
        if (pixStride == 1) {
            for (row in 0 until ph) { buf.position(row * rowStride); buf.put(src, row * pw, pw) }
        } else {
            for (row in 0 until ph) for (col in 0 until pw) buf.put(row * rowStride + col * pixStride, src[row * pw + col])
        }
    }

    private fun fill(img: Image, y: ByteArray, u: ByteArray, v: ByteArray, w: Int, h: Int) {
        val p = img.planes
        putPlane(p[0].buffer, p[0].rowStride, p[0].pixelStride, y, w, h)
        putPlane(p[1].buffer, p[1].rowStride, p[1].pixelStride, u, w / 2, h / 2)
        putPlane(p[2].buffer, p[2].rowStride, p[2].pixelStride, v, w / 2, h / 2)
    }

    /**
     * Codifica [cards] en [out] (MP4). [width] es 720 o 1080 (el alto sale de 9:16). Devuelve false si el celular no pudo
     * (no hay codificador compatible, falta memoria, etc.); en ese caso no deja archivos a medias. Se puede cancelar.
     */
    suspend fun encode(cards: List<Bitmap>, width: Int, reduce: Boolean, out: File, onProgress: (Float) -> Unit): Boolean =
        withContext(Dispatchers.Default) {
            if (cards.isEmpty()) return@withContext false
            val (w, h) = froomVideoSize(width)
            val total = froomFrameCount(cards.size, SEC_PER_CARD)
            val fade = if (reduce) 0f else FADE_SEC
            var encoder: MediaCodec? = null
            var muxer: MediaMuxer? = null
            var started = false
            try {
                val planes = cards.map { c ->
                    val scaled = if (c.width == w && c.height == h) c else Bitmap.createScaledBitmap(c, w, h, true)
                    try { toYuv(scaled, w, h) } finally { if (scaled !== c) scaled.recycle() }
                }
                val fmt = MediaFormat.createVideoFormat(MIME, w, h).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                    setInteger(MediaFormat.KEY_BIT_RATE, if (w >= 1080) 5_000_000 else 2_500_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, FROOM_FPS)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                }
                val enc = MediaCodec.createEncoderByType(MIME)
                encoder = enc
                enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                enc.start()
                val mux = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                muxer = mux
                val info = MediaCodec.BufferInfo()
                val by = ByteArray(w * h); val bu = ByteArray(w * h / 4); val bv = ByteArray(w * h / 4)
                var track = -1; var frame = 0; var inputDone = false; var outputDone = false
                while (!outputDone) {
                    ensureActive()
                    if (!inputDone) {
                        val idx = enc.dequeueInputBuffer(10_000)
                        if (idx >= 0) {
                            val pts = frame * 1_000_000L / FROOM_FPS
                            if (frame >= total) {
                                enc.queueInputBuffer(idx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val f = froomFrame(frame, cards.size, SEC_PER_CARD, fade)
                                val image = enc.getInputImage(idx) ?: error("El codificador no acepta este formato")
                                if (f.mix <= 0f || f.card == f.next) {
                                    val p = planes[f.card]; fill(image, p.y, p.u, p.v, w, h)
                                } else {
                                    val a = planes[f.card]; val b = planes[f.next]
                                    blend(a.y, b.y, f.mix, by); blend(a.u, b.u, f.mix, bu); blend(a.v, b.v, f.mix, bv)
                                    fill(image, by, bu, bv, w, h)
                                }
                                enc.queueInputBuffer(idx, 0, w * h * 3 / 2, pts, 0)
                                frame++
                                if (frame % 5 == 0) onProgress((frame.toFloat() / total).coerceAtMost(0.99f))
                            }
                        }
                    }
                    val oi = enc.dequeueOutputBuffer(info, 10_000)
                    when {
                        oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = mux.addTrack(enc.outputFormat); mux.start(); started = true }
                        oi >= 0 -> {
                            val buf = enc.getOutputBuffer(oi) ?: error("Sin buffer de salida")
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                            if (info.size > 0 && started) {
                                buf.position(info.offset); buf.limit(info.offset + info.size)
                                mux.writeSampleData(track, buf, info)
                            }
                            enc.releaseOutputBuffer(oi, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        }
                    }
                }
                onProgress(1f)
                true
            } catch (e: CancellationException) {
                out.delete(); throw e
            } catch (e: Throwable) {
                out.delete(); false
            } finally {
                runCatching { encoder?.stop() }
                runCatching { encoder?.release() }
                runCatching { if (started) muxer?.stop() }
                runCatching { muxer?.release() }
            }
        }

    /** Copia el video a la galería (Películas/Arcadia) y borra el temporal. Devuelve su Uri o null si falló. */
    fun saveToGallery(ctx: Context, f: File, name: String): Uri? = runCatching {
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Arcadia")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv) ?: return@runCatching null
        ctx.contentResolver.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o) } }
        if (Build.VERSION.SDK_INT >= 29) {
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        }
        uri
    }.getOrNull().also { f.delete() }
}
