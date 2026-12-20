package com.bibliotecayt.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.bibliotecayt.App
import com.bibliotecayt.data.hapticAllowed
import com.bibliotecayt.data.hapticPattern
import com.bibliotecayt.data.hapticSpec

/**
 * Respuesta háptica (vibración corta). Se puede apagar en general o por sección (Ajustes → Gestos y vibración).
 * Cuesta casi nada de batería: son pulsos de 20 a 60 ms, solo cuando vos tocás.
 */
object Haptics {
    private val vib: Vibrator? by lazy {
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) (App.instance.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            else @Suppress("DEPRECATION") (App.instance.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
        }.getOrNull()
    }

    /** [area] = sección (select, reorder, swipe, menu, like, player, nav). [kind] = tick (suave), click o heavy (marcado). */
    fun fire(area: String, kind: String = "tick") {
        val s = App.settings
        if (!hapticAllowed(s.hapticOn, s.hapticOff, area)) return
        if (!systemAllows()) return
        vibrate(kind)
    }

    /** Respeta el ajuste del sistema "Vibración al tocar" (Ajustes de Android → Sonido y vibración). */
    private fun systemAllows(): Boolean = runCatching {
        android.provider.Settings.System.getInt(App.instance.contentResolver, android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1
    }.getOrDefault(true)

    /** Para el botón "Probar": vibra con la intensidad elegida aunque la sección esté apagada. */
    fun test() = vibrate("click")

    private fun vibrate(kind: String) {
        val v = vib ?: return
        runCatching {
            if (!v.hasVibrator()) return
            val strength = App.settings.hapticStrength
            val pat = hapticPattern(strength, kind)
            if (pat != null && Build.VERSION.SDK_INT >= 26) {
                val amps = if (v.hasAmplitudeControl()) pat.amplitudes else IntArray(pat.amplitudes.size) { if (pat.amplitudes[it] > 0) VibrationEffect.DEFAULT_AMPLITUDE else 0 }
                v.vibrate(VibrationEffect.createWaveform(pat.timings, amps, -1))
                return
            }
            val spec = hapticSpec(strength, if (pat != null) "click" else kind)
            if (Build.VERSION.SDK_INT >= 26) {
                val amp = if (v.hasAmplitudeControl()) spec.amplitude else VibrationEffect.DEFAULT_AMPLITUDE
                v.vibrate(VibrationEffect.createOneShot(spec.durationMs, amp))
            } else @Suppress("DEPRECATION") v.vibrate(spec.durationMs)
        }
    }
}
