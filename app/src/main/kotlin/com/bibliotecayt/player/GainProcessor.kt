package com.bibliotecayt.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.bibliotecayt.data.GainController
import com.bibliotecayt.data.TRIM_MIN_SILENCE_US
import com.bibliotecayt.data.TRIM_PADDING_US
import java.nio.ByteBuffer

/** Valores que el servicio le pasa al procesador de audio (se leen desde el hilo de audio). */
object GainBus {
    /** Fundido de los bordes de la canción (1 = volumen normal). */
    @Volatile var edge: Float = 1f
    /** Normalización de volumen entre canciones. */
    @Volatile var normalize: Boolean = false
}

/**
 * Etapa de volumen dentro del procesamiento de audio: fundido entre canciones y normalización (ver [GainController]).
 * Solo trabaja con audio PCM de 16 bits (lo normal); con otro formato se desactiva sola y el audio pasa igual.
 */
@UnstableApi
class GainProcessor : BaseAudioProcessor() {
    private val ctl = GainController()
    private var scratch = ShortArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        ctl.sampleRate = inputAudioFormat.sampleRate
        ctl.channels = inputAudioFormat.channelCount
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes < 2) { inputBuffer.position(inputBuffer.limit()); return }
        val samples = bytes / 2
        if (scratch.size < samples) scratch = ShortArray(samples)
        inputBuffer.asShortBuffer().get(scratch, 0, samples)
        inputBuffer.position(inputBuffer.position() + samples * 2)
        ctl.process(scratch, samples, GainBus.edge, GainBus.normalize)
        val out = replaceOutputBuffer(samples * 2)
        for (i in 0 until samples) out.putShort(scratch[i])
        out.flip()
    }

    /** Fin de una canción: la próxima se vuelve a medir. */
    override fun onQueueEndOfStream() { ctl.newTrack() }
}

/**
 * Renderers de ExoPlayer con la salida de audio de Arcadia: la etapa de volumen y, si «Sin pausas» está activo (ver ajustes),
 * el recorte de silencios largos. El recorte se activa con `player.setSkipSilenceEnabled`; el ajuste de posición lo hace Media3.
 */
@UnstableApi
class ArcadiaRenderers(ctx: Context) : DefaultRenderersFactory(ctx) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(false)                       // la etapa de volumen trabaja con 16 bits
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessorChain(
                DefaultAudioSink.DefaultAudioProcessorChain(
                    arrayOf<AudioProcessor>(GainProcessor()),
                    SilenceSkippingAudioProcessor(TRIM_MIN_SILENCE_US, TRIM_PADDING_US, 1024.toShort()),
                    SonicAudioProcessor()
                )
            )
            .build()
}
