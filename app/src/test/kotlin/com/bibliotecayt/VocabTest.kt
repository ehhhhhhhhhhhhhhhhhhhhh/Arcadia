package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VocabTest {
    private fun eng(vararg p: Pair<String, String>) = VocabEngine(p.associate { it.first to (it.second to "") })

    @Test fun listaPorPlaylist() {
        val e = eng("playlist" to "playlist")
        assertEquals("Agregar a una playlist", e.apply("Agregar a una lista"))
        assertEquals("Nueva playlist", e.apply("Nueva lista de reproducción"))
        assertEquals("Playlists", e.apply("Listas"))
        assertEquals("Quitar de esta playlist", e.apply("Quitar de esta lista"))
        assertEquals("PLAYLISTS", e.apply("LISTAS"))
    }

    @Test fun noTocaPalabrasParecidas() {
        val e = eng("playlist" to "playlist")
        assertEquals("Un listado largo", e.apply("Un listado largo"))
        assertEquals("alistar", e.apply("alistar"))
        assertEquals("", e.apply(""))
    }

    @Test fun unaSolaPasadaNoReemplazaLoNuevo() {
        // "Biblioteca" pasa a llamarse "Mi lista": el cambio de "lista" -> "playlist" no debe tocarlo
        val e = eng("library" to "Mi lista", "playlist" to "playlist")
        assertEquals("Mi lista y playlist", e.apply("Biblioteca y lista"))
    }

    @Test fun favoritasPorMeGusta() {
        val e = eng("favorites" to "Me gusta")
        assertEquals("Me gusta", e.apply("Favoritas"))
        assertEquals("Quitar de Me gusta", e.apply("Quitar de Favoritas"))
    }

    @Test fun sinCambiosSiEsIgualAlOriginalOEstaVacio() {
        assertTrue(VocabEngine(emptyMap()).isEmpty)
        assertTrue(eng("playlist" to "lista").isEmpty)
        assertTrue(eng("playlist" to "  ").isEmpty)
        assertEquals("lista", eng("playlist" to "lista").apply("lista"))
    }

    @Test fun pluralPropioSePuedeElegir() {
        val e = VocabEngine(mapOf("song" to ("tema" to "temas")))
        assertEquals("12 temas, 1 tema", e.apply("12 canciones, 1 canción"))
        val auto = VocabEngine(mapOf("song" to ("tema" to "")))
        assertEquals("3 temas", auto.apply("3 canciones"))
    }

    @Test fun pluralesAutomaticos() {
        assertEquals("playlists", defaultPlural("playlist"))
        assertEquals("hits", defaultPlural("hit"))
        assertEquals("temas", defaultPlural("tema"))
        assertEquals("luces", defaultPlural("luz"))
        assertEquals("canciones", defaultPlural("canción"))
        assertEquals("colores", defaultPlural("color"))
        assertEquals("Favoritas", defaultPlural("Favoritas"))
        assertEquals("discos", defaultPlural("disco"))
        assertEquals("mix", defaultPlural("mix"))
    }

    @Test fun guardarYLeerVocabulario() {
        val m = mapOf("playlist" to ("playlist" to "playlists"), "song" to ("tema" to ""))
        val back = parseVocab(encodeVocab(m))
        assertEquals(m, back)
        assertEquals(emptyMap<String, Pair<String, String>>(), parseVocab("basura\nnoexiste=algo|\nplaylist=|x"))
        // los separadores no se pueden colar en los nombres
        assertEquals("a b", parseVocab(encodeVocab(mapOf("song" to ("a|b" to ""))))["song"]!!.first)
    }

    @Test fun mayusculasDelOriginal() {
        val e = eng("album" to "disco")
        assertEquals("Disco", e.apply("Álbum"))
        assertEquals("discos", e.apply("álbumes"))
        assertEquals("Ir al disco", e.apply("Ir al álbum"))
    }

    @Test fun nombresConMayusculasPropiasNoSeBajan() {
        val e = eng("froom" to "Arcadia Mix")
        assertEquals("Tu Arcadia Mix", e.apply("Tu Arcadia Froom"))
        val d = eng("radio" to "DJ Set")
        assertEquals("Iniciar DJ Set", d.apply("Iniciar radio"))
    }
}
