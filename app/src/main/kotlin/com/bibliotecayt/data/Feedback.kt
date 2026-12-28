package com.bibliotecayt.data

import com.bibliotecayt.App
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Confirmación visual breve («pop») al marcar ❤️ o agregar a la cola, venga el gesto de donde venga
 * (menú, deslizar, reproductor…). Solo lo muestra FeedbackHost; si el ajuste está apagado no hace nada.
 */
object Feedback {
    enum class Kind { HEART, QUEUE, NEXT }
    class Pop(val id: Long, val kind: Kind)

    val current = MutableStateFlow<Pop?>(null)
    private var seq = 0L
    const val SHOW_MS = 700L

    fun pop(kind: Kind) { if (App.settings.feedbackAnim) current.value = Pop(++seq, kind) }
    fun clear(id: Long) { if (current.value?.id == id) current.value = null }
}
