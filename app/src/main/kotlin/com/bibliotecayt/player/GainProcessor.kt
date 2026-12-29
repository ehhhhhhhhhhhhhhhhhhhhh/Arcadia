package com.bibliotecayt.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.bibliotecayt.data.GainController
import com.bibliotecayt.data.TailTrimmer
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Valores que el servicio le pasa al procesador de audio (se leen desde el hilo de audio). */
object GainBus {
    /** Fundido de los bordes de la canción (1 = volumen normal). */
    @Volatile var edge: Float = 1f
    /** Normalización de volumen entre canciones. */
    @Volatile var normalize: Boolean = false
    /** «Sin pausas» / fundido: recortar lo que sobra después del último sonido. */
    @Volatile var trimTail: Boolean = false
    /** La canción está llegando al final (solo ahí puede recortarse). */
    @Volatile var tail: Boolean = false
}

/**
 * Etapa de Arcadia dentro del procesamiento de audio: recorte inteligente del final ([TailTrimmer]), fundido entre canciones y
 * normalización ([GainController]). Solo trabaja con PCM de 16 bits (lo normal); con otro formato se desactiva sola y el audio pasa igual.
 */
@UnstableApi
class GainProcessor : BaseAudioProcessor() {
    private val ctl = GainController()
    private val trimmer = TailTrimmer()
    private var scratch = ShortArray(0)
    private var out = ShortArray(0)
    private var outLen = 0
    private var ending: ByteBuffer? = null        // lo que queda de la cola al terminar la canción
    private val collect: (ShortArray, Int) -> Unit = { data, n ->
        if (outLen + n > out.size) out = out.copyOf(maxOf(out.size * 2, outLen + n))
        System.arraycopy(data, 0, out, outLen, n)
        outLen += n
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes < 2) { inputBuffer.position(inputBuffer.limit()); return }
        val samples = bytes / 2
        if (scratch.size < samples) scratch = ShortArray(samples)
        inputBuffer.asShortBuffer().get(scratch, 0, samples)
        inputBuffer.position(inputBuffer.limit())
        outLen = 0
        trimmer.push(scratch, samples, GainBus.trimTail && GainBus.tail, collect)
        if (outLen == 0) return                   // todo retenido: se decide cuando vuelva a sonar algo o al terminar
        ctl.process(out, outLen, GainBus.edge, GainBus.normalize)
        val buffer = replaceOutputBuffer(outLen * 2)
        for (i in 0 until outLen) buffer.putShort(out[i])
        buffer.flip()
    }

    override fun onQueueEndOfStream() {
        outLen = 0
        trimmer.finish(collect)
        if (outLen > 0) {
            ctl.process(out, outLen, GainBus.edge, GainBus.normalize)
            val b = ByteBuffer.allocateDirect(outLen * 2).order(ByteOrder.nativeOrder())
            for (i in 0 until outLen) b.putShort(out[i])
            b.flip()
            ending = b
        }
        ctl.newTrack()                            // la próxima canción se vuelve a medir
    }

    override fun getOutput(): ByteBuffer {
        val normal = super.getOutput()
        if (normal.hasRemaining()) return normal
        val last = ending ?: return normal
        ending = null
        return last
    }

    override fun isEnded(): Boolean = super.isEnded() && ending == null

    override fun onFlush() {
        ctl.sampleRate = inputAudioFormat.sampleRate
        ctl.channels = inputAudioFormat.channelCount
        trimmer.configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        ending = null
    }

    override fun onReset() { trimmer.reset(); ending = null; scratch = ShortArray(0); out = ShortArray(0) }
}

/**
 * Renderers de ExoPlayer con la salida de audio de Arcadia. El recorte de silencios de Media3 NO se usa: cortaba en medio de la
 * canción y se oía como microcortes; del final se ocupa [GainProcessor].
 */
@UnstableApi
class ArcadiaRenderers(ctx: Context) : DefaultRenderersFactory(ctx) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(false)                       // la etapa de Arcadia trabaja con 16 bits
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessorChain(DefaultAudioSink.DefaultAudioProcessorChain(GainProcessor()))
            .build()
}
