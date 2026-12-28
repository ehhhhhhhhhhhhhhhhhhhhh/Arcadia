package com.bibliotecayt.data

import com.bibliotecayt.App
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * «Deshacer» genérico: quien quita algo (una canción de una lista, una lista entera, una canción de la cola) deja acá
 * un mensaje y la forma de volver atrás. Solo hay uno a la vez (el más nuevo); a los segundos se descarta solo.
 */
object Undo {
    class Item(val id: Long, val message: String, val restore: suspend () -> Unit)

    val current = MutableStateFlow<Item?>(null)
    private var seq = 0L

    const val SHOW_MS = 7_000L

    fun offer(message: String, restore: suspend () -> Unit) { current.value = Item(++seq, message, restore) }

    /** Descarta el aviso [id] (o el actual si no se indica), sin restaurar. */
    fun dismiss(id: Long? = null) { if (id == null || current.value?.id == id) current.value = null }

    fun perform() {
        val it = current.value ?: return
        current.value = null
        App.scope.launch { runCatching { it.restore() }.onFailure { toast("No se pudo deshacer") } }
    }
}
