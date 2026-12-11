package com.bibliotecayt.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.bibliotecayt.App
import com.bibliotecayt.data.VocabEngine
import com.bibliotecayt.data.encodeVocab
import com.bibliotecayt.data.parseVocab

/**
 * Vocabulario propio: cambia cómo se muestran "lista", "Favoritas", "Biblioteca"… (Ajustes → Nombres).
 * Solo cambia el texto que se ve; tus datos (títulos, listas, álbumes) no se tocan.
 */
object Vocab {
    private var version by mutableIntStateOf(0)          // leerla en una pantalla hace que se actualice al cambiar un nombre
    private var engine: VocabEngine? = null

    private fun engine(): VocabEngine = engine ?: VocabEngine(parseVocab(App.settings.vocab)).also { engine = it }

    /** Nombres elegidos: id -> (singular, plural). */
    fun custom(): Map<String, Pair<String, String>> { version; return parseVocab(App.settings.vocab) }

    fun set(id: String, singular: String, plural: String) {
        val m = LinkedHashMap(parseVocab(App.settings.vocab))
        if (singular.isBlank()) m.remove(id) else m[id] = singular.trim() to plural.trim()
        save(m)
    }

    fun resetAll() = save(emptyMap())

    private fun save(m: Map<String, Pair<String, String>>) {
        App.settings.vocab = encodeVocab(m)
        engine = VocabEngine(parseVocab(App.settings.vocab))
        version++
    }

    fun apply(text: String): String { version; return engine().apply(text) }
}

/** Texto de la app con los nombres propios aplicados (solo para textos fijos de la app, nunca para títulos de canciones o listas). */
fun v(text: String): String = Vocab.apply(text)
