package com.bibliotecayt.data

/*
 * Índice de Ajustes y buscador local (parte pura: sin Android, se prueba en la JVM).
 *
 * El buscador funciona sin internet, ignora mayúsculas y tildes, tolera errores de tipeo y entiende términos
 * aproximados ("portada" encuentra también carátula, imagen, cover…). Cada resultado dice el nombre exacto del ajuste
 * y dónde está (Página › Sección); al tocarlo se abre esa página y la fila queda resaltada.
 *
 * IMPORTANTE: los títulos de este índice tienen que ser iguales a los que muestra SettingsScreen.kt.
 * SettingsIndexTest lee SettingsScreen.kt y falla si un ajuste visible no está acá o si acá hay uno que no existe.
 */

data class SettingsPageInfo(val key: String, val title: String, val summary: String, val group: String)

data class SettingEntry(
    val page: String,
    val section: String,
    val title: String,
    val summary: String = "",
    val keywords: String = "",
    /** Título armado en tiempo de ejecución (listas, enums): no se busca como texto literal en SettingsScreen.kt. */
    val dynamic: Boolean = false
)

data class SettingHit(val entry: SettingEntry, val score: Double)

object SettingsGroups {
    const val LOOK = "Apariencia"
    const val MUSIC = "Mi música"
    const val PLAY = "Reproducción y audio"
    const val DISCOVER = "Descubrir"
    const val DATA = "Datos y descargas"
    const val SAFE = "Privacidad y sistema"
    val order = listOf(LOOK, MUSIC, PLAY, DISCOVER, DATA, SAFE)
}

val SETTINGS_PAGES: List<SettingsPageInfo> = listOf(
    SettingsPageInfo("look", "Apariencia", "Tema, color, texto y esquinas", SettingsGroups.LOOK),
    SettingsPageInfo("nav", "Navegación", "Barra inferior, pestañas y animaciones", SettingsGroups.LOOK),
    SettingsPageInfo("gestures", "Gestos y vibración", "Deslizar canciones y respuesta háptica", SettingsGroups.LOOK),
    SettingsPageInfo("names", "Nombres", "Cambiá cómo se llaman lista, Favoritas y más", SettingsGroups.LOOK),
    SettingsPageInfo("widgets", "Widgets", "Cuatro modelos, color, esquinas, texto y transparencia", SettingsGroups.LOOK),
    SettingsPageInfo("lib", "Biblioteca", "Orden, índice A–Z e importar carpetas", SettingsGroups.MUSIC),
    SettingsPageInfo("albums", "Álbumes", "Cuadrícula, orden y álbumes completos", SettingsGroups.MUSIC),
    SettingsPageInfo("artists", "Artistas y radios", "Lista de artistas y radios inteligentes", SettingsGroups.MUSIC),
    SettingsPageInfo("songs", "Canciones: filas, datos y menú", "Qué se ve en cada fila, en Información y en el menú ⋮", SettingsGroups.MUSIC),
    SettingsPageInfo("lists", "Listas del sistema", "Más reproducidas, recientes y favoritas", SettingsGroups.MUSIC),
    SettingsPageInfo("likes", "Me gusta y descargadas", "Botón ♥, Favoritas y check azul", SettingsGroups.MUSIC),
    SettingsPageInfo("meta", "Datos de las canciones", "Completar álbum, año y más", SettingsGroups.MUSIC),
    SettingsPageInfo("player", "Reproductor", "Fondo, carátula, botones y mini reproductor", SettingsGroups.PLAY),
    SettingsPageInfo("lyrics", "Letras", "Buscar letras y cómo se ven", SettingsGroups.PLAY),
    SettingsPageInfo("queue", "Cola y errores", "Cola infinita, audio con otras apps y qué hacer si una canción falla", SettingsGroups.PLAY),
    SettingsPageInfo("stream", "Audio en la nube y caché", "Calidad, precarga, caché y reproducir desde la búsqueda", SettingsGroups.PLAY),
    SettingsPageInfo("bg", "Notificación y segundo plano", "Controles, batería y cierre", SettingsGroups.PLAY),
    SettingsPageInfo("reco", "Recomendaciones", "Mixes, radios y \"no me gusta\"", SettingsGroups.DISCOVER),
    SettingsPageInfo("froom", "Arcadia Froom", "Tus resúmenes como historias, video, avisos y tus datos", SettingsGroups.DISCOVER),
    SettingsPageInfo("power", "Ahorro de datos y batería", "Modos de consumo, reglas por función y gasto real", SettingsGroups.DATA),
    SettingsPageInfo("dl", "Descargas", "Calidad, carpeta, red y validación", SettingsGroups.DATA),
    SettingsPageInfo("privacy", "Privacidad y conexiones", "Qué se envía, a quién y para qué", SettingsGroups.SAFE),
    SettingsPageInfo("maint", "Copia, actualizaciones y mantenimiento", "Actualizar Arcadia, copia de seguridad, espacio y diagnóstico", SettingsGroups.SAFE)
)

fun settingsPageTitle(key: String): String = SETTINGS_PAGES.firstOrNull { it.key == key }?.title ?: "Ajustes"

private fun e(page: String, section: String, title: String, summary: String = "", kw: String = "", dynamic: Boolean = false) =
    SettingEntry(page, section, title, summary, kw, dynamic)

private const val NET_KW = "wifi wi-fi datos moviles internet red conexion permitir bloquear apagar regla megas plan"

val SETTINGS_ENTRIES: List<SettingEntry> = buildList {
    // ---- (las funciones nuevas viven ahora cada una en su página)
    // ---- Arcadia Froom
    add(e("froom", "Ver mi resumen", "Abrir Arcadia Froom", "Semana, mes, año o siempre, como historias", "froom resumen wrapped historias estadisticas año mes semana compartir video ver"))
    add(e("froom", "Cómo se ve", "Pasar las historias solas", "Cada una dura unos segundos; mantené apretado para pausar", "autoplay automatico pasar historias segundos pausa tocar"))
    add(e("froom", "Cómo se ve", "Reducir el movimiento", "Sin pasar solas y sin fundidos, ni en pantalla ni en el video", "animaciones movimiento accesibilidad mareo fundidos reducir quieto"))
    add(e("froom", "Cómo se ve", "Calidad del video", "Video vertical sin sonido: 720 o 1080", "mp4 video vertical 720 1080 resolucion calidad historia exportar"))
    add(e("froom", "Avisos", "Avisarme cuando hay un resumen nuevo", "El del mes y el del año, sin tareas en segundo plano", "notificacion aviso resumen mensual anual froom alerta"))
    add(e("froom", "Mis datos", "Registrar mis reproducciones", "Con fecha, para estadísticas y Froom", "historial registro reproducciones guardar fecha privacidad apagar"))
    add(e("froom", "Mis datos", "Exportar mi historial", "Un archivo CSV con fecha, canción y artista", "exportar historial csv descargar datos copia reproducciones"))
    add(e("froom", "Mis datos", "Borrar el historial de Froom", "Se borra el registro con fecha", "borrar eliminar historial froom estadisticas privacidad cero"))
    add(e("artists", "Artistas", "Perfiles completos de artistas", "Foto, biografía y discografía al tocar un artista (usa internet)", "artista cantante bio discografia foto perfil seguir"))
    add(e("lib", "Índice A–Z", "Índice A–Z", "Barra para saltar por letra en listas largas", "abecedario letras saltar rapido indice rueda"))
    add(e("albums", "Álbumes completos", "Completar álbumes solos", "Al guardar una canción con álbum, completa el resto del álbum", "disco completar automatico album pistas"))
    add(e("albums", "Álbumes completos", "También al reproducir una canción", "Completa el álbum de lo que suena", "disco completar automatico album reproducir sonando cada cancion"))
    add(e("gestures", "Deslizar una canción", "Deslizar canciones", "Cada lado hace lo que elijas", "gesto gestos deslizar swipe arrastrar fila cancion costado accion"))
    add(e("gestures", "Deslizar una canción", "Deslizar hacia la derecha", "Qué hace deslizar hacia la derecha", "gesto deslizar derecha swipe cola siguiente playlist quitar lista favorito descargar"))
    add(e("gestures", "Deslizar una canción", "Deslizar hacia la izquierda", "Qué hace deslizar hacia la izquierda", "gesto deslizar izquierda swipe cola siguiente playlist quitar lista favorito descargar"))
    add(e("gestures", "Vibración (respuesta háptica)", "Vibrar al tocar", "Interruptor general", "vibracion vibrar haptico haptica respuesta tactil motor"))
    add(e("gestures", "Vibración (respuesta háptica)", "Intensidad de la vibración", "Suave, media o fuerte", "vibracion fuerza suave fuerte intensidad haptico"))
    add(e("gestures", "Vibración (respuesta háptica)", "Seleccionar canciones", "Al mantener apretado y al marcar", "vibracion seleccionar seleccion mantener apretado haptico", dynamic = true))
    add(e("gestures", "Vibración (respuesta háptica)", "Reordenar", "Al empezar a arrastrar", "vibracion reordenar arrastrar mover haptico", dynamic = true))
    add(e("gestures", "Vibración (respuesta háptica)", "Gestos de deslizar", "Cuando un deslizamiento hace su acción", "vibracion deslizar gesto haptico", dynamic = true))
    add(e("gestures", "Vibración (respuesta háptica)", "Menús de canciones", "Al mantener apretado para abrir el menú", "vibracion menu mantener apretado haptico", dynamic = true))
    add(e("gestures", "Vibración (respuesta háptica)", "Corazón (me gusta)", "Al marcar o quitar un ♥", "vibracion corazon favorito me gusta haptico", dynamic = true))
    add(e("gestures", "Vibración (respuesta háptica)", "Botones del reproductor", "Reproducir/pausa, siguiente y anterior", "vibracion reproductor botones pausa siguiente haptico", dynamic = true))
    add(e("gestures", "Vibración (respuesta háptica)", "Cambiar de pestaña", "Al pasar de una pestaña a otra", "vibracion pestaña navegacion haptico", dynamic = true))
    add(e("gestures", "Vibración (respuesta háptica)", "Probar la vibración", "Vibra una vez", "vibracion probar test haptico"))
    add(e("names", "Nombres de la app", "Volver a los nombres originales", "Quita todos los cambios de nombres", "nombres vocabulario restaurar original lista playlist favoritas"))
    add(e("names", "Nombres de la app", "Listas de reproducción", "Cambiá cómo se llama", "nombre renombrar cambiar vocabulario playlist lista favoritas me gusta biblioteca cola tema disco", dynamic = true))
    add(e("names", "Nombres de la app", "Favoritas", "Cambiá cómo se llama", "nombre renombrar cambiar vocabulario playlist lista favoritas me gusta biblioteca cola tema disco", dynamic = true))
    add(e("names", "Nombres de la app", "Biblioteca", "Cambiá cómo se llama", "nombre renombrar cambiar vocabulario playlist lista favoritas me gusta biblioteca cola tema disco", dynamic = true))
    add(e("names", "Nombres de la app", "Cola", "Cambiá cómo se llama", "nombre renombrar cambiar vocabulario playlist lista favoritas me gusta biblioteca cola tema disco", dynamic = true))
    add(e("names", "Nombres de la app", "Álbum", "Cambiá cómo se llama", "nombre renombrar cambiar vocabulario playlist lista favoritas me gusta biblioteca cola tema disco", dynamic = true))
    add(e("names", "Nombres de la app", "Artista", "Cambiá cómo se llama", "nombre renombrar cambiar vocabulario playlist lista favoritas me gusta biblioteca cola tema disco", dynamic = true))
    add(e("names", "Nombres de la app", "Canción", "Cambiá cómo se llama", "nombre renombrar cambiar vocabulario playlist lista favoritas me gusta biblioteca cola tema disco", dynamic = true))
    add(e("names", "Nombres de la app", "Radio", "Cambiá cómo se llama", "nombre renombrar cambiar vocabulario playlist lista favoritas me gusta biblioteca cola tema disco", dynamic = true))
    add(e("names", "Nombres de la app", "Descarga", "Cambiá cómo se llama", "nombre renombrar cambiar vocabulario playlist lista favoritas me gusta biblioteca cola tema disco", dynamic = true))
    add(e("names", "Nombres de la app", "Arcadia Froom", "Cambiá cómo se llama", "nombre renombrar cambiar vocabulario playlist lista favoritas me gusta biblioteca cola tema disco", dynamic = true))
    add(e("artists", "Radios", "Radios inteligentes", "Radios desde una canción, un álbum o un artista", "radio similares mix descubrir estacion"))

    // ---- Apariencia
    add(e("look", "Colores y texto", "Tema", "Claro, oscuro o negro AMOLED", "oscuro claro noche amoled negro modo sistema automatico dark"))
    add(e("look", "Colores y texto", "Color", "Paleta de la app", "acento paleta violeta coral durazno verde rojo azul rosa dinamico arcadia material logo"))
    add(e("look", "Colores y texto", "Tamaño de texto", "Más grande o más chico", "letra fuente tipografia grande chico lectura accesibilidad zoom"))
    add(e("look", "Colores y texto", "Esquinas de las portadas", "Rectas, suaves o redondeadas", "portada caratula redondeado bordes imagen cover cuadrada foto"))
    add(e("look", "Colores y texto", "Densidad de las listas", "Compacta, normal o cómoda", "espaciado filas separacion apretado compacta"))

    // ---- Navegación
    add(e("nav", "Diseño de la barra inferior", "Diseño", "Compacta, actual o flotante", "barra inferior navegacion compacta flotante moderna clasica botones"))
    add(e("nav", "Diseño de la barra inferior", "Velocidad de las animaciones", "De sin animaciones a lentas", "animacion transicion rapido lento fluidez efecto movimiento reducir"))
    add(e("nav", "Diseño de la barra inferior", "Animación al marcar ❤️ y agregar a la cola", "Un rebote breve de confirmación", "animacion corazon favorito cola agregar rebote confirmacion pop"))
    add(e("nav", "Diseño de la barra inferior", "Animación de entrada", "El logo se enciende y se acerca al abrir la app", "animacion entrada inicio logo splash arranque abrir intro barras"))
    add(e("nav", "Estilo del menú", "Menú", "Una pestaña por sección o Biblioteca tradicional", "tradicional pestanas biblioteca secciones clasico estilo"))
    add(e("nav", "Estilo del menú", "Deslizar para cambiar de pestaña", "Con el dedo hacia los costados", "swipe gesto costados dedo deslizar spotify"))
    add(e("nav", "Pestañas (ordenar y ocultar)", "Ordenar, ocultar y renombrar pestañas", "Subir, bajar, ocultar y cambiar el nombre", "orden barra inferior mostrar esconder nombre renombrar tab editar", dynamic = true))
    add(e("nav", "Comodidad", "Tocar la pestaña activa vuelve atrás o sube", "Sale del álbum, vuelve o va al principio", "tocar pestana volver atras subir inicio doble toque"))
    add(e("nav", "Comodidad", "Al tocar una canción, ir al reproductor", "O seguir donde estás con el mini reproductor", "abrir reproductor pantalla completa reproducir"))
    add(e("nav", "Comodidad", "Al abrir la app", "Preguntar, pestaña fija, la última o Inicio", "inicio arrancar abrir ultima pestana preguntar"))
    add(e("nav", "Comodidad", "Pestaña fija para abrir la app", "Con cuál empieza", "inicio arrancar abrir pestana principal"))
    add(e("nav", "Comodidad", "Reproductor", "Pestaña, pantalla superpuesta o las dos", "reproductor superpuesto overlay mini pestana pantalla completa"))
    add(e("nav", "Comodidad", "Etiquetas de la barra inferior", "Siempre, solo la activa u ocultas", "nombres textos iconos barra"))
    add(e("nav", "Comodidad", "Sección inicial (menú tradicional)", "Listas, álbumes, artistas…", "biblioteca clasico seccion inicial"))

    // ---- Biblioteca
    add(e("lib", "Canciones", "Ordenar por", "Título, artista, álbum, agregada…", "orden ordenar clasificar sort titulo artista album fecha duracion reproducciones"))
    add(e("lib", "Canciones", "Dirección", "A → Z o Z → A", "ascendente descendente invertir orden"))
    add(e("lib", "Canciones", "Números y símbolos", "Dónde van los que no empiezan con letra", "orden numeros simbolos principio final"))
    add(e("lib", "Canciones", "Al mantener apretada una canción", "Abrir el menú o seleccionar", "mantener apretada pulsacion larga seleccionar varias menu"))
    add(e("lib", "Índice A–Z", "Barra de desplazamiento rápido", "Manija a la derecha para recorrer listas largas sin índice A–Z", "barra lateral scroll deslizar rapido manija listas largas"))
    add(e("lib", "Índice A–Z", "Estilo del índice", "Columna, rueda o burbuja", "abecedario letras saltar rueda rail burbuja barra lateral"))
    add(e("lib", "Índice A–Z", "Mostrar el indicador lateral", "Las letras a un costado", "abecedario barra lateral letras columna"))
    add(e("lib", "Índice A–Z", "Mostrar la letra grande al arrastrar", "La letra que estás tocando", "abecedario letra grande indicador"))
    add(e("lib", "Importar", "Importar canciones desde una carpeta", "Usar los archivos donde están o moverlos", "carpeta musica almacenamiento agregar archivos mp3 escanear"))

    // ---- Álbumes
    add(e("albums", "Guardar álbumes", "Guardar álbumes automáticamente", "Al darle ♥ a una canción, al álbum, al reproducir o nunca", "guardar album automatico corazon like reproducir biblioteca"))
    add(e("albums", "Cuadrícula", "Álbumes por fila", "2 a 5 columnas", "columnas cuadricula tamano portadas grilla"))
    add(e("albums", "Cuadrícula", "Forma de la portada", "Cuadrada o rectangular", "portada caratula imagen cuadrada rectangular proporcion cover"))
    add(e("albums", "Cuadrícula", "Mostrar nombre del álbum", "Debajo de la portada", "portada titulo texto disco"))
    add(e("albums", "Cuadrícula", "Mostrar artista y cantidad", "Debajo del nombre", "artista cantidad canciones disco"))
    add(e("albums", "Cuadrícula", "Mostrar cantidad de canciones", "Cuántas tenés de cada álbum", "numero pistas total"))
    add(e("albums", "Orden y contenido", "Orden de los álbumes", "Por nombre, artista o más recientes", "ordenar clasificar disco fecha artista"))
    add(e("albums", "Orden y contenido", "Qué álbumes mostrar", "Todos, con ♥ o escuchados", "filtro favoritos escuchados biblioteca disco"))
    add(e("albums", "Orden y contenido", "Agrupar sueltas como \"Sencillos\"", "Canciones sin álbum, por artista", "singles sueltas sin album agrupar"))
    add(e("albums", "Orden y contenido", "Quitar el orden manual de álbumes", "Vuelve al orden elegido arriba", "reordenar manual arrastrar posicion restablecer"))
    add(e("albums", "Álbumes completos", "Qué canciones mostrar en el álbum", "Las guardadas, todas o ambas", "disco completo pistas faltantes saved all"))
    add(e("albums", "Álbumes completos", "Botón Completar álbum", "Mostrar el botón en el álbum", "completar disco pistas faltantes agregar"))

    // ---- Artistas y radios
    add(e("artists", "Artistas", "Qué artistas mostrar", "Seguidos, de mi biblioteca o ambos", "cantantes seguidos favoritos filtro lista"))
    add(e("artists", "Artistas", "Orden de los artistas", "Por nombre o por cantidad de canciones", "ordenar clasificar cantante"))
    add(e("artists", "Radios", "Tipo de radio predeterminado", "Del artista, parecidas o descubrir", "radio similares mix descubrir artista modo estacion"))
    add(e("artists", "Radios", "Radios con filtros de coherencia", "Evita karaokes, repetidas y artistas de más", "radio filtro karaoke duplicadas coherente inteligente limpiar"))

    // ---- Canciones: filas, datos y menú
    add(e("songs", "Filas de la lista", "Miniatura en las filas", "", "portada imagen foto caratula cover icono pequena"))
    add(e("songs", "Filas de la lista", "Nombre del álbum en las filas", "", "disco album fila"))
    add(e("songs", "Filas de la lista", "Tocar artista o álbum en las filas", "Abre su pantalla", "artista album tocar enlace ir fila link"))
    add(e("songs", "Filas de la lista", "Efecto de canción sonando", "Barras animadas, ruedita al cargar y fila resaltada", "sonando reproduciendo animacion ecualizador barras ahora efecto fila resaltar cargando"))
    add(e("songs", "Filas de la lista", "Duración en las filas", "", "tiempo minutos fila"))
    add(e("songs", "Filas de la lista", "Año en las filas", "", "fecha lanzamiento fila"))
    add(e("songs", "Filas de la lista", "Género en las filas", "", "estilo genero musical fila"))
    add(e("songs", "Filas de la lista", "Número de pista en las filas", "", "pista track numero orden album fila"))
    add(e("songs", "Filas de la lista", "Calidad en las filas", "Formato y bitrate", "formato bitrate m4a mp3 calidad audio fila"))
    add(e("songs", "Información de la canción", "Datos que se ven en Información", "Elegir y ordenar los datos", "info detalles campos ficha tecnica sello formato ruta archivo tamano"))
    add(e("songs", "Información de la canción", "Datos bajo el título del reproductor", "Álbum, año, género o pista", "reproductor debajo titulo informacion album ano genero"))
    add(e("songs", "Portadas", "Sacar bordes al elegir una portada", "Barras negras o marcos lisos de las imágenes de la galería", "portada caratula borde bordes marco barra negra recortar automatico galeria imagen editar ajustar mejorar"))
    add(e("songs", "Información de la canción", "Marcar canciones importadas", "Un símbolo en las que vienen de otra app", "importado marca simbolo icono spotify carpeta origen"))
    add(e("songs", "Menú ⋮ de las canciones", "Personalizar el menú ⋮", "Ocultar y ordenar las acciones", "tres puntos opciones acciones ocultar ordenar acomodar menu contextual"))
    add(e("songs", "Menú ⋮ de las canciones", "Volver al menú original", "", "restablecer menu opciones acciones tres puntos"))

    // ---- Listas del sistema
    add(e("lists", "Qué listas mostrar", "Mostrar u ocultar listas del sistema", "Favoritas, más reproducidas, recientes…", "playlists favoritas recientes reproducidas ocultar", dynamic = true))
    add(e("lists", "Agregadas recientemente", "Cantidad de canciones", "Cuántas se muestran", "recientes limite cantidad nuevas"))
    add(e("lists", "Más reproducidas", "Período al abrir", "Esta semana, este mes o siempre", "mas escuchadas top semana mes periodo"))

    // ---- Me gusta y descargadas
    add(e("likes", "Botón ♥", "Al tocar el ♥", "Guardar, elegir lista o descargar", "corazon me gusta favoritas like accion"))
    add(e("likes", "Botón ♥", "Descargar automáticamente lo que marco con ♥", "Además de guardarlo en Favoritas", "corazon bajar automatico favoritas offline"))
    add(e("likes", "Botón ♥", "Botón ♥ en la notificación", "Guardar en Favoritas sin abrir la app", "corazon notificacion me gusta aviso"))
    add(e("likes", "Descargadas", "Check azul en lo descargado", "En playlists y canciones", "tilde descargado offline marca azul"))
    add(e("likes", "Descargadas", "Tocar el check azul elimina el archivo", "Pide confirmación; la canción sigue en tu biblioteca", "borrar eliminar archivo descargado check azul liberar espacio"))

    // ---- Datos de las canciones
    add(e("meta", "Completar datos que faltan", "Completar año y datos extra solos", "Género y año sin que lo pidas", "metadatos automatico anio genero sello etiquetas internet"))
    add(e("meta", "Completar datos que faltan", "Completar todos mis álbumes", "Busca la lista de canciones de cada álbum", "completar disco pistas faltantes todos biblioteca masivo lote", dynamic = true))
    add(e("meta", "Completar datos que faltan", "Completar álbum, año y más de las descargadas", "En segundo plano", "metadatos etiquetas album ano buscar faltantes itunes", dynamic = true))

    // ---- Letras
    add(e("lyrics", "Pantalla del reproductor", "Mostrar la tarjeta de letra", "Abajo del reproductor", "lyrics letra tarjeta karaoke cancion"))
    add(e("lyrics", "Pantalla del reproductor", "Resaltar la línea que suena", "Si la letra es sincronizada", "sincronizada karaoke linea resaltar lyrics"))
    add(e("lyrics", "Pantalla del reproductor", "Tamaño de la letra", "De 12 a 30 sp", "texto fuente grande chico lyrics"))
    add(e("lyrics", "Pantalla del reproductor", "Buscar la letra sola", "Al empezar cada canción, según el modo de consumo", "automatica lyrics lrclib internet datos"))
    add(e("lyrics", "Buscar todas", "Buscar la letra de todas mis canciones", "En segundo plano", "lyrics lrclib masiva todas", dynamic = true))
    add(e("lyrics", "Buscar todas", "Borrar todas las letras", "Incluye las que escribiste", "eliminar lyrics limpiar"))

    // ---- Reproductor
    add(e("player", "Entre canciones", "Transición entre canciones", "Normal, sin pausas o con fundido", "sin pausas gapless crossfade fundido silencio transicion espacios vacios entre canciones"))
    add(e("player", "Entre canciones", "Duración del fundido", "Segundos de fundido entre canciones", "fundido crossfade segundos duracion transicion"))
    add(e("player", "Entre canciones", "Normalizar el volumen", "Todas las canciones suenan parecido", "normalizacion volumen nivel parejo loudness replaygain"))
    add(e("player", "Pantalla del reproductor", "Fondo animado", "Los colores de la portada se mueven despacio mientras suena", "fondo animado movimiento colores portada bateria"))
    add(e("player", "Pantalla del reproductor", "Fondo del reproductor", "Cómo cambia el color al cambiar de canción", "color portada degradado transicion suave instantaneo fijo estatico brusco cambio fondo"))
    add(e("player", "Pantalla del reproductor", "Color de fondo", "Mezcla, tono predominante o bordes", "color fondo portada mezcla predominante dominante bordes luz degradado brillo imagen tono"))
    add(e("player", "Pantalla del reproductor", "Intensidad del brillo de los bordes", "De 30 a 100 %", "bordes luz brillo intensidad fondo portada color"))
    add(e("player", "Pantalla del reproductor", "Botón de salida de audio", "Bluetooth, USB, TV y paneles del sistema", "dispositivo externo bluetooth chromecast tv salida parlante cast"))
    add(e("player", "Pantalla del reproductor", "Botón de descarga junto al ♥", "Flecha, rueda o check azul", "bajar descargar corazon boton"))
    add(e("player", "Pantalla del reproductor", "Recordar dónde quedé al cerrar la app", "Cola, canción, minuto, repetir y aleatorio", "reanudar continuar posicion cola guardar"))
    add(e("player", "Pantalla del reproductor", "Tamaño de la carátula", "Pequeña, media o grande", "portada caratula imagen cover grande chica"))
    add(e("player", "Pantalla del reproductor", "Esquinas de la carátula", "Rectas o redondeadas", "portada caratula bordes redondeado imagen"))
    add(e("player", "Botones", "Botones de adelantar y retroceder", "", "saltar segundos seek avanzar retroceder"))
    add(e("player", "Botones", "Segundos de salto", "5, 10, 15 o 30 s", "adelantar retroceder seek"))
    add(e("player", "Botones", "Botón anterior: volver al inicio si pasaron", "Segundos antes de reiniciar la canción", "anterior atras previo reiniciar inicio cancion umbral retroceder"))
    add(e("player", "Pantalla del reproductor", "Mantener la pantalla encendida", "Solo con el reproductor abierto", "pantalla apagar encendida bateria wake"))
    add(e("player", "Mini reproductor", "Botón siguiente", "En el mini reproductor", "mini siguiente boton"))
    add(e("player", "Mini reproductor", "Barra de progreso", "Apagada ahorra batería", "mini progreso barra bateria"))

    // ---- Cola y audio
    add(e("queue", "Al pausar", "Bajar el volumen de a poco al pausar", "Un fundido corto en vez de cortar el sonido", "pausa fundido fade volumen gradual suave"))
    add(e("queue", "Cola", "Cola infinita", "Siempre, solo en la nube o desactivada", "autoplay siguientes parecidas radio automatica agregar"))
    add(e("queue", "Cola", "Límite de canciones en la cola", "Sin límite a 500", "maximo cantidad cola"))
    add(e("queue", "Cola", "Tocar una canción reproduce toda la lista", "Apagado: suena solo esa canción", "lista reproducir cola toque"))
    add(e("queue", "Audio", "Pausar al desconectar auriculares", "", "auriculares cable bluetooth desconectar pausa"))
    add(e("queue", "Audio", "Pausar con llamadas y otras apps", "Respetar el foco de audio de Android", "llamada foco audio interrupciones pausa"))
    add(e("queue", "Si una canción falla", "Pasar a la siguiente si no se puede reproducir", "Apagado: se detiene y te deja elegir", "error falla saltar siguiente reintentar trabada"))
    add(e("queue", "Si una canción falla", "Intentos antes de rendirse", "Antes de pasar a la siguiente o detenerse", "reintentos error falla trabada intentos"))

    // ---- Streaming y caché
    add(e("stream", "Escuchar en la nube", "Calidad con WiFi", "Mejor o baja", "streaming calidad audio wifi bitrate"))
    add(e("stream", "Escuchar en la nube", "Calidad con datos móviles", "Mejor o baja (ahorra datos)", "streaming calidad audio datos moviles megas ahorro bitrate"))
    add(e("stream", "Escuchar en la nube", "Precargar la siguiente canción", "Saltar es instantáneo; usa datos", "precarga prefetch siguiente datos"))
    add(e("stream", "Escuchar en la nube", "Precargar solo con WiFi", "", "precarga prefetch wifi datos"))
    add(e("stream", "Reproducir desde la búsqueda", "Dejar listo el audio de los resultados", "Ninguno, el primero o los 3 primeros", "buscador busqueda resultados rapido tarda demora cargar arranque precarga datos lento instantaneo"))
    add(e("stream", "Reproducir desde la búsqueda", "Al tocar un resultado", "Una sola canción o toda la lista", "buscador busqueda tocar reproducir lista sola cancion siguientes"))
    add(e("stream", "Reproducir desde la búsqueda", "Botón rápido en cada resultado", "A continuación, a la cola o ninguno", "buscador busqueda boton rapido cola siguiente continuacion agregar"))
    add(e("stream", "Reproducir desde la búsqueda", "Esconder el teclado al reproducir", "", "buscador busqueda teclado ocultar cerrar"))
    add(e("stream", "Escuchar en la nube", "Motor de búsqueda y audio", "Only YouTube-DLP, InnerTube primero o carrera", "motor yt-dlp ytdlp innertube carrera simultanea busqueda audio extraccion youtube"))
    add(e("stream", "Escuchar en la nube", "Tipo de precarga", "Inteligente o canción completa", "precarga completa inteligente progresiva cancion entera cache"))
    add(e("stream", "Escuchar en la nube", "Segundos que se precargan", "10 a 60 s", "precarga prefetch segundos datos"))
    add(e("stream", "Caché de audio", "Tamaño máximo", "Hasta cuánto guarda de lo escuchado", "cache almacenamiento espacio mb gb limite"))
    add(e("stream", "Caché de audio", "Borrar caché de audio", "", "limpiar cache liberar espacio eliminar"))
    add(e("stream", "Caché de audio", "Borrar caché de imágenes", "Las portadas se vuelven a bajar", "limpiar cache imagenes portadas liberar espacio eliminar"))

    // ---- Recomendaciones
    add(e("reco", "Qué se recomienda", "Estilo de las recomendaciones", "Parecidas, equilibrado o música nueva", "recomendaciones descubrir conocer nueva parecidas similar mismo estilo variedad sorpresa"))
    add(e("reco", "Qué se recomienda", "De qué se parte", "Todo, solo favoritos, solo escuchado o reciente", "recomendaciones favoritos me gusta corazon historial escuchado reciente origen base semilla"))
    add(e("reco", "Qué se recomienda", "Filtro de novedad", "Sin canciones ya escuchadas o solo artistas nuevos", "recomendaciones nuevas solo nuevo desconocidos artistas no conozco repetidas ya escuche"))
    add(e("reco", "Secciones de Inicio", "Tu mix diario", "Qué listas arma Inicio", "recomendaciones mix diario seccion inicio ocultar apagar", dynamic = true))
    add(e("reco", "Secciones de Inicio", "Radio de cada artista", "Qué listas arma Inicio", "recomendaciones radio artista seccion inicio ocultar apagar", dynamic = true))
    add(e("reco", "Secciones de Inicio", "Descubrí artistas nuevos", "Qué listas arma Inicio", "recomendaciones artistas nuevos descubrir seccion inicio ocultar apagar", dynamic = true))
    add(e("reco", "Secciones de Inicio", "Más del artista que más escuchás", "Qué listas arma Inicio", "recomendaciones mas de artista seccion inicio ocultar apagar", dynamic = true))
    add(e("reco", "Secciones de Inicio", "Tus más escuchadas / favoritas", "Qué listas arma Inicio", "recomendaciones mas escuchadas favoritas seccion inicio ocultar apagar", dynamic = true))
    add(e("reco", "Actualización", "Actualizar solas cada", "6 horas a nunca", "recomendaciones actualizar refrescar horas frecuencia datos ahorro manual"))
    add(e("reco", "Actualización", "Actualizar ahora", "Arma las listas de nuevo", "recomendaciones actualizar ahora refrescar recalcular"))
    add(e("reco", "Recomendaciones", "Recomendaciones", "Mixes, radios y artistas nuevos", "mixes radio descubrir sugerencias inicio"))
    add(e("reco", "Recomendaciones", "Radios por artista", "Cuántas se muestran", "radio artista cantidad"))
    add(e("reco", "Recomendaciones", "Canciones por lista", "8 a 30", "cantidad lista mix"))
    add(e("reco", "Recomendaciones", "Incluir canciones que ya tengo", "", "guardadas biblioteca repetidas"))
    add(e("reco", "Recomendaciones", "Borrar historial de escucha", "Reinicia las recomendaciones", "privacidad limpiar historia eliminar reproducciones"))

    // ---- Ahorro de datos y batería
    add(e("power", "Modo de consumo", "Modo de consumo", "Normal, ultra rendimiento, ahorro o ultra ahorro", "bateria energia ahorro rendimiento ultra normal modo datos consumo efectos"))
    for (f in NetFeature.values()) add(e("power", "Reglas por función", f.label, f.detail, NET_KW, dynamic = true))
    add(e("power", "Datos móviles", "Mostrar los datos móviles gastados hoy en el reproductor", "Un contador discreto", "contador consumo megas medidor plan gasto"))
    add(e("power", "Datos móviles", "Avisar al pasar este tope mensual de datos móviles", "Sin aviso o un tope", "limite megas gb plan aviso alerta mes"))
    add(e("power", "Consumo real", "Período del consumo", "Hoy, 7 días o 30 días", "estadisticas gasto megas modulo consumo medicion"))
    add(e("power", "Consumo real", "Borrar el registro de consumo", "", "reiniciar contador limpiar estadisticas datos"))

    // ---- Descargas
    add(e("dl", "Al descargar", "Descarga rápida", "Audio original directo, sin convertir", "descarga rapida directa lenta tarda yt-dlp ffmpeg conversion cache velocidad etiquetas"))
    add(e("dl", "Al descargar", "Mostrar opciones al pegar o compartir un link", "Apagado: descarga directo", "pegar compartir enlace url preguntar opciones"))
    add(e("dl", "Al descargar", "Tipo predeterminado", "Música o video", "audio video formato"))
    add(e("dl", "Al descargar", "Saltear canciones que ya tengo", "", "duplicadas repetidas evitar"))
    add(e("dl", "Al descargar", "Revisar el archivo al terminar la descarga", "Comprueba que se pueda reproducir", "validar verificar ffprobe integridad corrupto archivo"))
    add(e("dl", "Calidad y espacio", "Música", "M4A original o MP3 liviano", "calidad audio m4a mp3 bitrate tamano espacio"))
    add(e("dl", "Calidad y espacio", "Video (MP4)", "De 360p a máxima", "calidad video resolucion 720 1080"))
    add(e("dl", "Dónde se guarda", "Carpeta de descargas", "Dónde quedan las canciones", "carpeta almacenamiento ubicacion guardar sd tarjeta musica"))
    add(e("dl", "Dónde se guarda", "Volver a la carpeta de la app", "", "carpeta almacenamiento ubicacion interna"))
    add(e("dl", "Red", "Descargas simultáneas", "1 a 3", "paralelas velocidad bajar"))
    add(e("dl", "Red", "Límite de velocidad", "Sin límite a 2 MB/s", "velocidad limitar ancho banda red"))
    add(e("dl", "Red", "Reintentos si falla", "2, 5 o 10", "error fallo reintentar"))
    add(e("dl", "Red", "Esperas progresivas entre reintentos", "Espera un poco más cada vez", "reintentos fallo espera backoff red"))
    add(e("dl", "Red", "Solo con WiFi", "", "wifi datos moviles megas descargar red"))

    // ---- Widgets
    add(e("widgets", "Estilo", "Color del fondo", "Noche, negro, violeta claro, coral o claro", "widget color fondo violeta coral noche negro claro tema estilo"))
    add(e("widgets", "Estilo", "Esquinas", "Redondeadas o rectas", "widget esquinas bordes redondeado recto cuadrado"))
    add(e("widgets", "Estilo", "Tamaño del texto", "Chico, normal o grande", "widget texto letra tamaño grande chico"))
    add(e("widgets", "Transparencia", "Opacidad del fondo", "0 a 100 %", "widget transparencia fondo alpha pantalla inicio"))
    add(e("widgets", "Qué mostrar", "Mostrar el artista", "Debajo del título", "widget artista nombre texto ocultar"))
    add(e("widgets", "Qué mostrar", "Mostrar el botón aleatorio", "Solo en el widget grande", "widget aleatorio shuffle boton ocultar"))
    add(e("widgets", "Qué mostrar", "Mostrar el botón ♥", "Solo en el widget grande", "widget corazon me gusta favorita boton ocultar"))
    add(e("widgets", "Agregar a la pantalla de inicio", "Widget chico", "", "widget pantalla inicio agregar anadir"))
    add(e("widgets", "Agregar a la pantalla de inicio", "Widget grande", "", "widget pantalla inicio agregar anadir"))
    add(e("widgets", "Agregar a la pantalla de inicio", "Widget mini", "Portada, play y siguiente", "widget pantalla inicio agregar anadir mini pequeño"))
    add(e("widgets", "Agregar a la pantalla de inicio", "Widget portada", "Portada grande con el título y play", "widget pantalla inicio agregar anadir portada caratula cuadrado"))
    add(e("widgets", "Agregar a la pantalla de inicio", "Widget letra", "Portada grande y letra sincronizada", "widget letra sincronizada bloqueo pantalla bloqueada lockscreen karaoke portada"))
    add(e("widgets", "Agregar a la pantalla de inicio", "Letra en el widget «Letra»", "Muestra la línea de la letra que suena", "widget letra sincronizada bloqueo actualizar"))

    // ---- Notificación y segundo plano
    add(e("bg", "Notificación del reproductor", "Permiso de notificaciones", "Si falta, no se ve el control", "aviso permiso notificacion control reproduccion"))
    add(e("bg", "Notificación del reproductor", "Ajustes del canal \"Reproducción\"", "Pantalla de bloqueo, prioridad y sonido", "notificacion canal bloqueo prioridad sonido aviso"))
    add(e("bg", "Notificación del reproductor", "Botón ♥ en la notificación", "", "corazon notificacion me gusta aviso"))
    add(e("bg", "Segundo plano", "Detener la música al deslizar la app", "Apagado: sigue sonando", "cerrar app recientes segundo plano parar musica"))
    add(e("bg", "Segundo plano", "Optimización de batería", "Elegí \"Sin restricciones\"", "bateria energia restriccion android cierre segundo plano"))

    // ---- Privacidad y conexiones
    add(e("privacy", "Todo junto", "Apagar todas las conexiones externas", "Usá la biblioteca sin internet", "offline sin conexion avion privacidad bloquear internet todo apagar"))
    add(e("privacy", "Todo junto", "Volver a las reglas del modo de consumo", "Deja cada conexión como la define el modo", "restablecer predeterminado conexiones reglas"))
    for (f in NetFeature.values()) add(e("privacy", "Conexiones a internet", f.label, f.detail, "privacidad que se envia servidor youtube lrclib itunes github permitir bloquear apagar", dynamic = true))
    add(e("privacy", "Lo que se guarda en tu celular", "Guardar el historial detallado de reproducciones", "Con fecha; lo usan las estadísticas y Arcadia Froom", "historial historia estadisticas registro reproducciones fecha privacidad froom wrapped"))
    add(e("privacy", "Lo que se guarda en tu celular", "Borrar el historial detallado", "Estadísticas y resúmenes con fecha", "eliminar historial privacidad estadisticas froom"))

    // ---- Mantenimiento
    add(e("maint", "Espacio", "Limpiar espacio", "Restos, caché, portadas y archivos sueltos sin uso", "limpiar liberar espacio cache portadas huerfanos sueltos temporales almacenamiento"))
    add(e("maint", "Espacio", "Volver a los datos previos a la última actualización", "Solo si algo se rompió al actualizar", "restaurar recuperar base datos actualizacion rota copia previa deshacer"))
    add(e("maint", "Diagnóstico de reproducción", "Batería sin restricciones", "Si la música se corta sola con la pantalla apagada", "bateria restricciones optimizacion segundo plano se corta para sola desaparece notificacion ahorro energia"))
    add(e("maint", "Diagnóstico de reproducción", "Ver diagnóstico", "Por qué se cerró la app, errores y velocidad de resolución", "diagnostico errores crash cierre motivo log tarda cargar canciones lentas resolucion compartir"))
    add(e("maint", "Diagnóstico de reproducción", "Medir y optimizar yt-dlp", "Elige el método más rápido para obtener el audio", "yt-dlp medir optimizar lento tarda extraccion javascript quickjs arranque diagnostico velocidad cliente"))
    add(e("maint", "Diagnóstico de reproducción", "Optimizar yt-dlp solo", "Mide y elige el método más rápido en segundo plano", "yt-dlp optimizar automatico solo segundo plano cliente rapido lento"))
    add(e("maint", "Importar", "Importar listas de Spotify", "Desde un archivo exportado o un enlace público; revisás lo dudoso", "spotify importar lista playlist csv json exportify enlace link traer migrar canciones youtube music coincidencias"))
    add(e("maint", "Espacio", "Revisar canciones repetidas", "Busca copias y te deja elegir cuáles quitar", "duplicadas repetidas copias limpiar espacio liberar mismo tema dos veces"))
    add(e("maint", "Espacio", "Borrar archivos temporales", "Restos de descargas interrumpidas", "limpiar liberar espacio temporales incompletas"))
    add(e("maint", "Copia de seguridad", "Exportar", "Ajustes, playlists e historial", "backup respaldo copia guardar exportar"))
    add(e("maint", "Copia de seguridad", "Restaurar", "Desde un archivo exportado", "backup respaldo copia importar recuperar"))
    add(e("maint", "Reproducción guardada", "Olvidar cola y posición guardadas", "", "reiniciar cola borrar posicion reanudar"))
    add(e("maint", "Ayuda", "Ver introducción", "Repasá cómo funciona Arcadia en unos pasos", "introduccion tutorial ayuda bienvenida guia empezar como funciona"))
    add(e("maint", "Actualizaciones de Arcadia", "Buscar avisos de versiones nuevas", "Consulta liviana en GitHub, como mucho dos veces por día", "actualizar arcadia version nueva actualizacion aviso github apk descargar"))
    add(e("maint", "Actualizaciones de Arcadia", "Versión instalada", "Número de versión de Arcadia en este celular", "version instalada numero arcadia actual"))
    add(e("maint", "Actualizaciones de Arcadia", "Ver la actualización disponible", "Cambios, tamaño y botón para instalar", "actualizar arcadia disponible instalar cambios novedades"))
    add(e("maint", "Actualizaciones de Arcadia", "Buscar ahora", "Consulta si hay una versión nueva y te la ofrece", "actualizar arcadia buscar ahora version nueva comprobar"))
    add(e("maint", "Motor de descarga (yt-dlp)", "Actualizar automáticamente", "Como máximo una vez por día", "motor yt-dlp ytdlp actualizacion github"))
    add(e("maint", "Motor de descarga (yt-dlp)", "Actualizar ahora", "Probá esto si falla una descarga", "motor yt-dlp ytdlp actualizacion arreglar error descargas github", dynamic = true))
}

// ---------------------------------------------------------------- búsqueda

private val STOP = setOf("de", "la", "el", "los", "las", "y", "en", "del", "para", "con", "un", "una", "al", "mi", "mis", "se", "que", "a", "o", "por", "lo")

/** Grupos de palabras que significan casi lo mismo (ya normalizadas: sin tildes ni mayúsculas). */
private val SYNONYMS: List<Set<String>> = listOf(
    setOf("portada", "portadas", "caratula", "caratulas", "cover", "covers", "imagen", "imagenes", "foto", "fotos", "tapa", "arte", "miniatura", "artwork", "ilustracion"),
    setOf("bateria", "energia", "consumo", "ahorro", "ahorrar", "autonomia", "carga"),
    setOf("datos", "internet", "red", "conexion", "conexiones", "megas", "online", "linea"),
    setOf("wifi", "inalambrica"),
    setOf("letra", "letras", "lyrics", "karaoke"),
    setOf("tema", "oscuro", "claro", "amoled", "noche", "dark", "light"),
    setOf("descargar", "descarga", "descargas", "bajar", "download"),
    setOf("cola", "queue", "siguientes"),
    setOf("orden", "ordenar", "clasificar", "sort", "ordenado", "acomodar"),
    setOf("artista", "artistas", "cantante", "cantantes", "interprete"),
    setOf("album", "albumes", "disco", "discos"),
    setOf("radio", "radios", "estacion", "similares", "mix"),
    setOf("borrar", "eliminar", "limpiar", "quitar", "vaciar", "suprimir"),
    setOf("copia", "respaldo", "backup", "exportar", "restaurar", "recuperar"),
    setOf("privacidad", "seguridad", "permisos", "privado"),
    setOf("notificacion", "notificaciones", "aviso", "avisos", "alerta"),
    setOf("animacion", "animaciones", "transicion", "transiciones", "efecto", "efectos", "movimiento", "fluidez"),
    setOf("menu", "opciones", "acciones", "contextual"),
    setOf("pestana", "pestanas", "barra", "navegacion", "tab", "tabs"),
    setOf("fuente", "tipografia", "texto", "tamano"),
    setOf("widget", "widgets", "escritorio"),
    setOf("reproductor", "player"),
    setOf("espacio", "almacenamiento", "memoria", "liberar"),
    setOf("favorito", "favoritos", "favoritas", "corazon", "like"),
    setOf("offline", "desconectado", "avion"),
)

/** Minúsculas, sin tildes, "wi-fi" = "wifi", solo letras y números separados por un espacio. */
fun settingsNorm(s: String): String {
    var t = norm(s)
    t = t.replace("wi-fi", "wifi").replace("wi fi", "wifi")
    return t.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
}

private fun words(s: String): List<String> = settingsNorm(s).split(' ').filter { it.isNotEmpty() }

/** Distancia de edición (con intercambio de letras vecinas) cortando apenas supera [max]; devuelve max+1 si se pasa. */
fun editDistance(a: String, b: String, max: Int): Int {
    if (a == b) return 0
    if (Math.abs(a.length - b.length) > max) return max + 1
    val n = a.length
    val m = b.length
    var prev2 = IntArray(m + 1)
    var prev = IntArray(m + 1) { it }
    var cur = IntArray(m + 1)
    for (i in 1..n) {
        cur[0] = i
        var rowMin = cur[0]
        for (j in 1..m) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
            cur[j] = v
            if (v < rowMin) rowMin = v
        }
        if (rowMin > max) return max + 1
        val t = prev2; prev2 = prev; prev = cur; cur = t
    }
    return prev[m]
}

/** Qué tan bien una palabra buscada coincide con una palabra del ajuste (0 = nada, 1 = exacta). */
internal fun wordMatch(t: String, w: String): Double {
    if (t == w) return 1.0
    if (t.length >= 2 && w.startsWith(t)) return 0.85
    if (w.length >= 4 && t.startsWith(w)) return 0.75           // "portadas" busca "portada"
    if (t.length >= 4 && w.contains(t)) return 0.6
    if (t.length >= 4 && w.length >= 3) {
        val maxD = if (t.length <= 5) 1 else 2
        val d = editDistance(t, w, maxD)
        if (d <= maxD) return 0.7 - 0.15 * (d - 1)
        // errores al final de una palabra larga que el usuario todavía está escribiendo
        if (w.length > t.length) {
            val cut = w.substring(0, t.length)
            val d2 = editDistance(t, cut, 1)
            if (d2 <= 1 && t.length >= 5) return 0.55
        }
    }
    return 0.0
}

private fun bestWord(t: String, ws: List<String>): Double {
    var best = 0.0
    for (w in ws) { val q = wordMatch(t, w); if (q > best) best = q; if (best >= 1.0) break }
    return best
}

private class Prepared(val e: SettingEntry) {
    val title = words(e.title)
    val kw = words(e.keywords)
    val where = words(settingsPageTitle(e.page) + " " + e.section)
    val summary = words(e.summary)
    val titleNorm = settingsNorm(e.title)
}

private const val W_TITLE = 10.0
private const val W_KW = 7.0
private const val W_WHERE = 4.0
private const val W_SUM = 3.0
private const val MIN_TOKEN = 2.0

private fun synonymsOf(t: String): Set<String> {
    val out = HashSet<String>()
    for (g in SYNONYMS) if (g.any { wordMatch(t, it) >= 0.85 }) out.addAll(g)
    out.remove(t)
    return out
}

private fun tokenScore(t: String, syn: Set<String>, p: Prepared): Double {
    var s = maxOf(W_TITLE * bestWord(t, p.title), W_KW * bestWord(t, p.kw), W_WHERE * bestWord(t, p.where), W_SUM * bestWord(t, p.summary))
    for (x in syn) {
        val v = 0.6 * maxOf(W_TITLE * bestWord(x, p.title), W_KW * bestWord(x, p.kw), W_SUM * bestWord(x, p.summary))
        if (v > s) s = v
    }
    return s
}

private val PREPARED: List<Prepared> by lazy { SETTINGS_ENTRIES.map { Prepared(it) } }

/** Busca ajustes. Devuelve los más parecidos primero; lista vacía si nada se parece. */
fun searchSettings(query: String, limit: Int = 12, entries: List<SettingEntry>? = null): List<SettingHit> {
    val all = settingsNorm(query).split(' ').filter { it.isNotEmpty() }
    if (all.isEmpty()) return emptyList()
    val toks = all.filter { it !in STOP }.ifEmpty { all }.distinct()
    val syns = toks.map { synonymsOf(it) }
    val prepared = if (entries == null) PREPARED else entries.map { Prepared(it) }
    val q = settingsNorm(query)
    val hits = ArrayList<SettingHit>()
    for (p in prepared) {
        var total = 0.0
        var missed = 0
        for ((i, t) in toks.withIndex()) {
            val s = tokenScore(t, syns[i], p)
            if (s >= MIN_TOKEN) total += s else missed++
        }
        if (missed > 0 && !(toks.size >= 3 && missed == 1)) continue
        if (total <= 0.0) continue
        if (p.titleNorm == q) total += 20.0 else if (p.titleNorm.startsWith(q)) total += 6.0 else if (p.titleNorm.contains(q)) total += 3.0
        total -= p.e.title.length * 0.01     // ante empate gana el título más corto
        hits.add(SettingHit(p.e, total))
    }
    return hits.sortedByDescending { it.score }.take(limit)
}

/** "Navegación › Comodidad": dónde está un ajuste. */
fun settingLocation(e: SettingEntry): String =
    settingsPageTitle(e.page) + if (e.section.isNotBlank() && e.section != settingsPageTitle(e.page)) " › " + e.section else ""
