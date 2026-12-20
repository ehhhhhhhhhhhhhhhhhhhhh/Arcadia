package com.bibliotecayt.data

/*
 * Pasos del asistente de bienvenida (puro: se prueba en la JVM). El texto se adapta al menú y al reproductor elegidos.
 * [tabKey]: pestaña real que se muestra detrás de la tarjeta mientras se explica ese paso (null = no cambia de pantalla).
 */
data class OnbStep(val title: String, val text: String, val tabKey: String?)

fun onboardingSteps(classicMenu: Boolean, overlayPlayer: Boolean): List<OnbStep> = listOf(
    OnbStep("Biblioteca",
        if (classicMenu) "Acá está tu música. Arriba elegís entre Canciones, Álbumes, Artistas, Videos y Listas."
        else "Tu música está repartida en pestañas: Canciones, Álbumes, Artistas, Videos y Listas.",
        "library"),
    OnbStep("Buscar", "Escribí una canción, un artista o un álbum. Tocá un resultado para escucharlo al instante, sin descargarlo.", "search"),
    OnbStep("Recomendaciones", "Música nueva a partir de lo que escuchás y guardás. Podés ajustar el estilo en Ajustes.", "home"),
    OnbStep("Reproductor",
        if (overlayPlayer) "Tocá la barra de abajo para abrir el reproductor a pantalla completa; deslizalo hacia abajo o usá «Atrás» para cerrarlo. La música sigue sonando con la pantalla apagada."
        else "Abrí el reproductor desde su pestaña o tocando la barra de abajo. La música sigue sonando con la pantalla apagada.",
        null),
    OnbStep("Favoritos y artistas", "El corazón guarda una canción en tu biblioteca. En el perfil de un artista podés seguirlo y marcarlo como favorito: son dos cosas distintas.", null),
    OnbStep("Descargas", "Descargá canciones o videos para escucharlos sin conexión. Los encontrás en tu Biblioteca y se conservan al actualizar.", null),
    OnbStep("Configuración", "En Ajustes cambiás el menú, el reproductor, las recomendaciones, el consumo de datos y mucho más. Hay un buscador para encontrar cualquier opción.", "config"),
    OnbStep("Actualizaciones", "Cuando haya una versión nueva te avisamos con un cartel: elegís actualizar ahora o más tarde. Se instala encima y no perdés nada.", null)
)

/** Navegación del asistente; nunca se sale del rango. */
fun onbNext(i: Int, size: Int): Int = (i + 1).coerceAtMost(size)       // size = terminó
fun onbBack(i: Int): Int = (i - 1).coerceAtLeast(0)
