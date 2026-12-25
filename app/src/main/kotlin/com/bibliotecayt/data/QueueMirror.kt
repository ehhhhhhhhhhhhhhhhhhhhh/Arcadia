package com.bibliotecayt.data

/*
 * Copia local de la cola para la pantalla "Cola" (parte pura: sin Android, se prueba en la JVM).
 *
 * El problema que resuelve: la cola real vive en el servicio de reproducción y sus cambios llegan a la pantalla con
 * un pequeño retraso. Si la pantalla se reconstruía con cada aviso, una fila arrastrada podía cambiar de identidad a
 * mitad del gesto, y si se movían dos canciones seguidas muy rápido, la segunda operación usaba posiciones viejas
 * (saltos, canciones duplicadas o "perdidas").
 *
 * Cómo funciona:
 *  - Cada fila tiene un identificador propio y estable ([Row.uid]) que no depende de su posición.
 *  - Mover o quitar se aplica al instante a la copia, y se manda a la cola real con las posiciones de la copia
 *    (la cola real procesa las órdenes en el mismo orden, así que llegan coherentes aunque se encadenen).
 *  - Mientras hubo una edición hace poco ([GRACE_MS]) se ignoran los estados intermedios que informa la cola real.
 *  - Cuando la cola real coincide con la copia, la edición queda confirmada; si pasó el tiempo y no coincide, manda la
 *    cola real (por ejemplo, si una orden falló) y las filas conservan su identificador cuando se puede.
 */
class QueueMirror<T>(private val keyOf: (T) -> String) {
    class Row<T>(val uid: Long, val item: T)

    companion object { const val GRACE_MS = 1500L }

    private var rows: List<Row<T>> = emptyList()
    private var nextUid = 1L
    private var lastEditMs = Long.MIN_VALUE / 2
    /** Identificador de la fila de la canción que suena (sigue a la canción aunque se la mueva). */
    var currentUid: Long = -1L; private set

    val size: Int get() = rows.size
    fun rows(): List<Row<T>> = rows
    fun rowAt(index: Int): Row<T>? = rows.getOrNull(index)
    fun indexOf(uid: Long): Int = rows.indexOfFirst { it.uid == uid }
    fun currentIndex(): Int = indexOf(currentUid)
    fun isDirty(nowMs: Long): Boolean = nowMs - lastEditMs < GRACE_MS

    private fun keys(l: List<Row<T>>) = l.map { keyOf(it.item) }

    /**
     * Toma el estado de la cola real. Devuelve true si cambió algo visible.
     * Mientras hay una edición reciente solo confirma coincidencias; ignora lo intermedio.
     */
    fun reconcile(items: List<T>, currentIndex: Int, nowMs: Long): Boolean {
        val newKeys = items.map(keyOf)
        if (newKeys == keys(rows)) {
            // misma cola: se actualizan los datos (por ejemplo la portada) conservando los identificadores
            val changed = rows.indices.any { rows[it].item !== items[it] }
            rows = rows.mapIndexed { i, r -> Row(r.uid, items[i]) }
            lastEditMs = Long.MIN_VALUE / 2                    // coincide con la cola real: la edición quedó confirmada
            val cur = syncCurrent(currentIndex)
            return changed || cur
        }
        if (isDirty(nowMs)) return false                       // estado intermedio de una edición en curso
        // la cola real manda: cada canción conserva su identificador (primero las que ya estaban, en orden)
        val pool = HashMap<String, ArrayDeque<Long>>()
        for (r in rows) pool.getOrPut(keyOf(r.item)) { ArrayDeque() }.addLast(r.uid)
        rows = items.map { Row(pool[keyOf(it)]?.removeFirstOrNull() ?: nextUid++, it) }
        syncCurrent(currentIndex)
        return true
    }

    private fun syncCurrent(index: Int): Boolean {
        val uid = rows.getOrNull(index)?.uid ?: -1L
        val changed = uid != currentUid
        currentUid = uid
        return changed
    }

    /** Mueve una fila (la copia se actualiza al instante). false si las posiciones no valen. */
    fun move(from: Int, to: Int, nowMs: Long): Boolean {
        if (from !in rows.indices || to !in rows.indices || from == to) return false
        val l = rows.toMutableList()
        l.add(to, l.removeAt(from))
        rows = l
        lastEditMs = nowMs
        return true
    }

    /** Marca "hay una edición en curso" (por ejemplo mientras se arrastra una fila): la cola real no pisa la copia. */
    fun touch(nowMs: Long) { lastEditMs = nowMs }

    /** Quita una fila. Devuelve la fila quitada o null si la posición no vale. */
    fun remove(index: Int, nowMs: Long): Row<T>? {
        if (index !in rows.indices) return null
        val l = rows.toMutableList()
        val r = l.removeAt(index)
        rows = l
        lastEditMs = nowMs
        if (r.uid == currentUid) {
            // la cola real va a pasar a la siguiente canción: la copia lo anticipa para que no quede sin marca
            currentUid = rows.getOrNull(index)?.uid ?: rows.lastOrNull()?.uid ?: -1L
        }
        return r
    }
}
