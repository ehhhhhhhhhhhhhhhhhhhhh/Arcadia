package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SettingsIndexTest {
    private fun pages(q: String, limit: Int = 12) = searchSettings(q, limit).map { it.entry.page }
    private fun titles(q: String, limit: Int = 12) = searchSettings(q, limit).map { it.entry.title }

    /** Todo el código de las pantallas de Ajustes (SettingsScreen.kt y SettingsMore.kt) junto. */
    private fun settingsSource(): String {
        val rel = "src/main/kotlin/com/bibliotecayt/ui"
        var d: File? = File(System.getProperty("user.dir")).absoluteFile
        while (d != null) {
            for (c in listOf(File(d, rel), File(d, "app/$rel"))) if (c.isDirectory) {
                val files = c.listFiles { f -> f.name.startsWith("Settings") && f.name.endsWith(".kt") }!!.sortedBy { it.name }
                assertTrue("faltan archivos de Ajustes", files.size >= 2)
                return files.joinToString("\n") { it.readText() }
            }
            d = d.parentFile
        }
        throw AssertionError("No encuentro las pantallas de Ajustes desde " + System.getProperty("user.dir"))
    }

    private fun literalTitles(src: String, fn: String): Set<String> =
        Regex("""\b$fn\(\s*"((?:[^"\\]|\\.)*)"""").findAll(src).map { it.groupValues[1].replace("\\\"", "\"") }
            .filter { !it.contains('$') }.toSet()

    // ------------------------------------------------------------ búsqueda
    @Test fun ignoresCaseAndAccents() {
        val a = titles("PORTADA"); val b = titles("portada"); val c = titles("pórtáda")
        assertTrue(a.isNotEmpty())
        assertEquals(a, b); assertEquals(b, c)
    }

    @Test fun portadaFindsImageAlbumAndPlayerSettings() {
        val p = pages("portada", 20).toSet()
        assertTrue("album: $p", "albums" in p)
        assertTrue("player: $p", "player" in p)
        assertTrue("look/songs/stream: $p", "look" in p || "songs" in p)
        assertTrue(titles("portada", 20).any { it.contains("portada", true) || it.contains("carátula", true) })
    }

    @Test fun synonymsFindTheSameSettings() {
        assertTrue("Tamaño de la carátula" in titles("portada", 20))
        assertTrue("Esquinas de las portadas" in titles("caratula", 20))
        assertTrue("Esquinas de las portadas" in titles("imagen", 25))
        assertTrue("Forma de la portada" in titles("cover", 20))
    }

    @Test fun toleratesTypos() {
        assertTrue("Esquinas de las portadas" in titles("portda", 20))
        assertTrue("Esquinas de las portadas" in titles("protada", 20))
        assertTrue("Cola infinita" in titles("cola infinta"))
        assertTrue("Opacidad del fondo" in titles("opacidd"))
        assertTrue("Optimización de batería" in titles("bateira"))
    }

    @Test fun wifiSpellings() {
        val a = titles("wifi", 20).toSet(); val b = titles("wi-fi", 20).toSet(); val c = titles("WiFi", 20).toSet()
        assertTrue(a.isNotEmpty()); assertEquals(a, b); assertEquals(a, c)
        assertTrue("Solo con WiFi" in a)
    }

    @Test fun batteryAndDataPointToThePowerPage() {
        assertTrue("power" in pages("bateria", 6))
        assertTrue("power" in pages("datos moviles", 8))
        assertTrue("Modo de consumo" in titles("ahorro", 8))
        assertTrue("Modo de consumo" in titles("ahorrar bateria", 8))
    }

    @Test fun exactTitleIsFirst() {
        for (e in SETTINGS_ENTRIES) {
            val top = searchSettings(e.title, 3).map { it.entry.title }
            assertTrue("\"${e.title}\" no aparece primero: $top", e.title in top)
        }
        assertEquals("Esquinas de las portadas", titles("Esquinas de las portadas").first())
        assertEquals("Tamaño de texto", titles("tamaño de texto").first())
    }

    @Test fun everyEntryIsFoundByItsOwnTitleWithTypos() {
        for (e in SETTINGS_ENTRIES.filter { it.title.length >= 8 }) {
            // una letra de menos en la palabra más larga (solo si tiene 5 letras o más: en palabras cortas un error es otra palabra)
            val w = e.title.split(' ').maxByOrNull { it.length }!!
            if (w.length < 5) continue
            val typo = e.title.replaceFirst(w, w.removeRange(w.length / 2, w.length / 2 + 1))
            assertTrue("\"$typo\" no encuentra \"${e.title}\"", searchSettings(typo, 12).any { it.entry === e })
        }
    }

    @Test fun nonsenseFindsNothing() {
        assertTrue(searchSettings("zzzzqqqq").isEmpty())
        assertTrue(searchSettings("   ").isEmpty())
        assertTrue(searchSettings("xkcd plumbus").isEmpty())
    }

    @Test fun commonPhrases() {
        assertTrue("Tema" in titles("modo oscuro", 6))
        assertTrue("Cola infinita" in titles("cola", 8))
        assertTrue(titles("borrar cache", 6).any { it.startsWith("Borrar caché") })
        assertTrue("Exportar" in titles("backup", 6))
        assertTrue("Borrar todas las letras" in titles("letras", 12) || "Mostrar la tarjeta de letra" in titles("letras", 12))
        assertTrue("Personalizar el menú ⋮" in titles("menu tres puntos", 6))
        assertTrue("Botón anterior: volver al inicio si pasaron" in titles("boton anterior", 6))
        assertTrue("Fondo del reproductor" in titles("fondo reproductor", 6))
        assertTrue("Apagar todas las conexiones externas" in titles("sin internet", 8))
        assertTrue("Índice A–Z" in titles("abecedario", 6) || "Estilo del índice" in titles("abecedario", 6))
    }

    @Test fun locationReadsPageAndSection() {
        val e = SETTINGS_ENTRIES.first { it.title == "Esquinas de las portadas" }
        assertEquals("Apariencia › Colores y texto", settingLocation(e))
        val p = SETTINGS_ENTRIES.first { it.title == "Modo de consumo" }
        assertEquals("Ahorro de datos y batería › Modo de consumo".replace(" › Modo de consumo", ""), settingLocation(p).substringBefore(" ›"))
    }

    @Test fun editDistanceBasics() {
        assertEquals(0, editDistance("abc", "abc", 2))
        assertEquals(1, editDistance("portada", "protada", 2))      // intercambio de letras vecinas
        assertEquals(1, editDistance("portada", "portda", 2))
        assertEquals(3, editDistance("gato", "perro", 2))           // se pasa: max + 1
    }

    // ------------------------------------------------------------ el índice y la pantalla dicen lo mismo
    @Test fun everyEntryPointsToAnExistingPage() {
        val keys = SETTINGS_PAGES.map { it.key }.toSet()
        for (e in SETTINGS_ENTRIES) assertTrue("página desconocida: ${e.page}", e.page in keys)
        assertEquals(SETTINGS_PAGES.size, keys.size)
        for (g in SETTINGS_PAGES.map { it.group }) assertTrue(g in SettingsGroups.order)
    }

    @Test fun everyPageHasSettingsInTheIndex() {
        for (p in SETTINGS_PAGES) assertTrue("la página ${p.key} no tiene ajustes en el índice", SETTINGS_ENTRIES.any { it.page == p.key })
    }

    @Test fun everyVisibleSettingIsIndexed() {
        val src = settingsSource()
        val indexed = SETTINGS_ENTRIES.map { it.title }.toSet()
        val settings = literalTitles(src, "SToggle") + literalTitles(src, "SChoice") + literalTitles(src, "SSlider")
        assertTrue("no encontré ajustes en el código", settings.size > 40)
        val missing = settings.filter { it !in indexed }
        assertTrue("Ajustes de la pantalla que faltan en SettingsIndex: $missing", missing.isEmpty())
        // las filas de acción (SRow con texto fijo) también se buscan, salvo las que solo informan
        val info = setOf("En uso", "Versión", "Letras guardadas", "Música y videos descargados", "Estado", "Datos móviles en los últimos 30 días", "Total medido por Android para Arcadia")
        val rows = literalTitles(src, "SRow").filter { it !in info }
        val missingRows = rows.filter { it !in indexed }
        assertTrue("Filas de acción que faltan en SettingsIndex: $missingRows", missingRows.isEmpty())
    }

    @Test fun everyIndexedTitleExistsOnTheScreen() {
        val src = settingsSource()
        for (e in SETTINGS_ENTRIES.filter { !it.dynamic }) {
            val lit = "\"" + e.title.replace("\"", "\\\"") + "\""
            assertTrue("\"${e.title}\" (${e.page}) está en el índice pero no en SettingsScreen.kt", src.contains(lit))
        }
    }

    @Test fun everySectionExistsOnTheScreen() {
        val src = settingsSource()
        for (e in SETTINGS_ENTRIES.filter { it.section.isNotBlank() }) {
            val lit = "\"" + e.section.replace("\"", "\\\"") + "\""
            assertTrue("la sección \"${e.section}\" (${e.title}) no está en SettingsScreen.kt", src.contains(lit))
        }
    }

    @Test fun everyNetFeatureHasSettingsAndDisclosure() {
        for (f in NetFeature.values()) {
            assertTrue(SETTINGS_ENTRIES.any { it.page == "power" && it.title == f.label })
            assertTrue(SETTINGS_ENTRIES.any { it.page == "privacy" && it.title == f.label })
        }
    }
}
