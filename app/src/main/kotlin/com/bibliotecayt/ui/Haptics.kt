package com.bibliotecayt.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.bibliotecayt.App
import com.bibliotecayt.data.hapticAllowed
import com.bibliotecayt.data.hapticSpec

/**
 * Respuesta háptica (vibración corta). Se puede apagar en general o por sección (Ajustes → Gestos y vibración).
 * Cuesta casi nada de batería: son pulsos de 7 a 60 ms, solo cuando vos tocás.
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
        vibrate(kind)
    }

    /** Para el botón "Probar": vibra con la intensidad elegida aunque la sección esté apagada. */
    fun test() = vibrate("click")

    private fun vibrate(kind: String) {
        val v = vib ?: return
        runCatching {
            if (!v.hasVibrator()) return
            val spec = hapticSpec(App.settings.hapticStrength, kind)
            if (Build.VERSION.SDK_INT >= 26) {
                val amp = if (v.hasAmplitudeControl()) spec.amplitude else VibrationEffect.DEFAULT_AMPLITUDE
                v.vibrate(VibrationEffect.createOneShot(spec.durationMs, amp))
            } else @Suppress("DEPRECATION") v.vibrate(spec.durationMs)
        }
    }
}
