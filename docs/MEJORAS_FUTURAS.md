# Arcadia — ideas de mejora a futuro

Comparación con Spotify, YouTube Music, Apple Music, Tidal, Deezer, Poweramp, Namida y Musicolet, de lo más chico a lo más grande.
Son **propuestas**: ninguna está implementada ni probada. La comparación sale de lo que sé de esas apps y puede estar desactualizada.
Prioridad: **A** = alto valor y poco riesgo · **B** = vale la pena · **C** = ambicioso o dudoso.

## 1. Detalles chicos (suelen notarse más de lo que parece)
- **A** Deshacer al quitar una canción o lista («Quitada · Deshacer»), como hace Spotify.
- **A** Vibración y animación breve al tocar ♥ y al agregar a la cola, con aviso corto «Agregada a la cola».
- **A** Mantener apretada una portada para verla en grande y guardarla o compartirla.
- **A** Contador de canciones y duración total en todas las listas, álbumes y artistas.
- **B** «Pegar enlace» en Buscar: detectar enlaces de YouTube en el portapapeles y ofrecer abrirlos.
- **B** Deslizar una fila a la derecha para «Reproducir a continuación» y a la izquierda para «Agregar a una lista».
- **B** Tocar el título en el reproductor para ir al álbum y el artista para ir al artista (ya hay botones; falta el toque directo).
- **B** Mostrar un punto o color en las canciones sin letra, sin año o sin género, y filtrar por eso.
- **B** Recordar la posición de desplazamiento y el filtro de cada pestaña al volver.
- **C** Ordenar manualmente las pestañas inferiores.

## 2. Reproductor
- **A** Mezcla suave (crossfade) configurable de 0 a 12 s y reproducción sin pausa entre canciones de un mismo álbum.
- **A** Normalización de volumen (ReplayGain / loudness) para que no suenen unas más fuerte que otras.
- **A** Temporizador de apagado con «terminar la canción actual» y atenuación gradual.
- **B** Ecualizador con preajustes y refuerzo de graves (Android ofrece `Equalizer`/`BassBoost`; depende del equipo).
- **B** Pantalla bloqueada: portada grande y letra sincronizada en el widget de Android 14+.
- **B** Cola con «Siguiente a continuación» separado de «Resto de la cola», como Spotify.
- **B** Modo «solo audio» con ahorro de datos al seleccionar calidad baja en datos móviles.
- **C** Modo auto (Android Auto): requiere `MediaBrowserService` bien armado y revisión de Google.
- **C** Escuchar en otro dispositivo (tipo Spotify Connect). Solo con un servidor propio: descartar por ahora.

## 3. Biblioteca y organización
- **A** Búsqueda dentro de la biblioteca con filtros combinables (año, género, artista, descargada, sin letra).
- **A** «Descargadas» ya existe; sumar «Sin conexión» como filtro visible en cualquier lista.
- **B** Listas inteligentes: «Más escuchadas del mes», «Agregadas hace poco», «No escuchadas», «Olvidadas hace un año».
- **B** Carpetas de listas y orden manual de las listas.
- **B** Etiquetas libres por canción (por ejemplo «gimnasio», «viaje») y filtros por etiqueta.
- **B** Detectar duplicados entre versiones (original / en vivo / remix) y proponer fusionarlos o separarlos.
- **B** Edición masiva de año, género y álbum con vista previa.
- **C** Importar listas de otras apps (el importador de Spotify es un buen comienzo; faltan Apple Music, Deezer y Tidal).

## 4. Descubrimiento
- **A** «Mix diario» y «Descubrimiento semanal» armados con tu historial local (sin enviar datos a nadie).
- **A** Radio a partir de una canción, un artista o un álbum con control de «más conocido / más nuevo».
- **B** Resumen anual tipo «Wrapped», generado en el celular y exportable como imagen.
- **B** Notificar lanzamientos nuevos de los artistas que seguís (revisión periódica y liviana).
- **B** «Porque escuchaste X» con explicación en las recomendaciones.
- **C** Letras con traducción y modo karaoke (hay que ver derechos y fuentes).

## 5. Letras
- **A** Letras sincronizadas línea por línea cuando la fuente las ofrezca, con tamaño y fondo ajustables.
- **B** Tocar una línea para saltar a ese momento.
- **B** Compartir una línea como tarjeta con la portada.
- **B** Editar o corregir una letra y guardarla en el dispositivo.

## 6. Descargas y almacenamiento
- **A** Descargar un álbum o lista completa con un solo botón y ver el progreso total.
- **A** Reintento automático al volver la red y solo con Wi-Fi si el usuario lo pide.
- **A** Verificar archivos descargados (tamaño y reproducibilidad) y avisar de los dañados.
- **B** Elegir calidad de descarga y mostrar el espacio que usará.
- **B** Limpieza inteligente: sugerir borrar descargas que no escuchás hace meses.
- **B** Exportar descargas a una carpeta elegida con etiquetas (título, artista, álbum, portada) completas.
- **C** Convertir a MP3 opcional (ya hay FFmpeg; el costo es batería y espacio).

## 7. Rendimiento y estabilidad
- **A** Perfiles de arranque (Baseline Profile) y medición con Macrobenchmark en un equipo real.
- **A** Reducir el uso de memoria: tamaño de portadas según la pantalla, caché con tope y liberación en `onTrimMemory`.
- **A** Panel de diagnóstico exportable para soporte (ya hay uno; sumar tiempos de arranque y de resolución de audio).
- **B** Pruebas instrumentadas de interfaz con Compose Test para la cola, el reproductor y la biblioteca.
- **B** Reporte de cierres propio (sin servicios externos) con envío opcional.
- **C** Módulos de Gradle separados para compilar más rápido.

## 8. Actualizaciones y distribución
- **A** Probar de punta a punta el flujo de GitHub con dos versiones de prueba y firmar con una clave propia respaldada en dos lugares.
- **A** Notas de versión dentro de la app tras actualizar («Qué hay de nuevo»).
- **B** Canal «beta» opcional además del estable.
- **B** Reversión: conservar el APK anterior para volver atrás si una versión falla.
- **C** Publicación en F-Droid o IzzyOnDroid (requiere compilación reproducible y sin binarios propietarios).

## 9. Accesibilidad y diseño
- **A** Descripciones de contenido para lectores de pantalla en todos los íconos y revisión de contraste.
- **A** Respetar el tamaño de letra del sistema y el modo de movimiento reducido (animaciones más simples).
- **B** Tema dinámico con los colores de la portada en toda la app, no solo en el reproductor.
- **B** Modo tableta y plegables con panel doble (lista + detalle).
- **B** Widgets con portada y controles en más tamaños.
- **C** Versión para Wear OS con controles básicos.

## 10. Privacidad y datos
- **A** Pantalla «Qué guarda Arcadia» con el historial, las búsquedas y las estadísticas, y botón para borrar cada una.
- **B** Copia de seguridad automática y cifrada en una carpeta a elección (por ejemplo con Syncthing o Drive del usuario).
- **B** Modo privado: no registrar historial ni afectar recomendaciones durante una sesión.
- **C** Sincronización entre dispositivos propios (requiere decidir dónde vive el dato).

## 11. Riesgos y límites a tener presentes
- La reproducción depende de servicios de YouTube que cambian sin aviso: conviene mantener varias vías de resolución y el actualizador de yt-dlp.
- Letras, portadas y metadatos de terceros tienen términos de uso propios: revisar cada fuente antes de ampliar su uso.
- Funciones de dispositivo (ecualizador, Android Auto, widgets) cambian entre fabricantes y versiones de Android: probar en equipos reales.
- Distribuir a mucha gente exige firma propia, política de privacidad y atención a derechos de autor.

## 12. Orden sugerido
1. Probar el flujo de actualización con clave propia y medir rendimiento en un celular real.
2. Crossfade, normalización de volumen y deshacer al quitar.
3. Descargar álbum o lista completa con reintentos y verificación.
4. Mix diario, listas inteligentes y notificación de lanzamientos.
5. Letras sincronizadas con toque para saltar.
6. Accesibilidad, panel de datos y «Qué hay de nuevo».
