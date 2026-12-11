# Historial de versiones anteriores (v3 a v5) — README original de Biblioteca YT

App Android (Kotlin + Jetpack Compose) para escuchar música en la nube, guardarla y manejar tu biblioteca.

## Cómo compilarla
1. Android Studio (Ladybug o más nuevo), JDK 17. File > Open > carpeta `BibliotecaYT` y esperar el Gradle Sync.
2. Para usarla de verdad instalá la variante **release** (Build Variants > release): la debug es mucho más lenta.
3. Windows: **no** pongas el proyecto dentro de OneDrive (da el error "Unable to delete directory"). Usá por ejemplo `C:\Proyectos\BibliotecaYT`.
   Los archivos de compilación ya van a `C:\Users\<vos>\.gradle-builds\`.

## Qué cambió en la v3
**Rendimiento (pensado para celulares lentos y cargados)**
- Búsqueda, radios y audio ya no usan Python (yt-dlp) en cada toque: se piden directo a la API de YouTube Music/YouTube (≈0,3–1 s). Si falla, vuelve solo a yt-dlp.
- Caché de audio (LRU): lo que escuchaste suena sin internet ni espera. La próxima canción se precarga (URL + primeros ~25 s).
- La biblioteca vive en memoria (se carga una vez al abrir): cambiar de pestaña es instantáneo. Filtrar y ordenar se hace en segundo plano y la posición de scroll se conserva.
- Ajustes ya no arma 70 controles de golpe: son menús con pocas filas.
- La cola que se manda al reproductor está limitada a 400 canciones (listas gigantes ya no traban).
- Imágenes: caché en RAM y disco acotada, formato liviano.

**Búsqueda como Spotify**: la pestaña Buscar → *Canciones* muestra solo temas oficiales (con álbum); *YouTube* sigue siendo el navegador de siempre.
**Recomendaciones (Inicio)**: Tu mix diario, Radio de tus artistas, Descubrí artistas nuevos, Más de tu artista top y Tus más escuchadas. Se calculan con todo tu historial acumulado (no solo lo reciente) y se guardan en disco.
**Mantener apretado** (o ⋮) en canciones, álbumes, listas, videos, resultados y cola abre un menú: reproducir a continuación, cola, agregar a lista, favorita, radio, editar título/artista/álbum, compartir, mover (subir/bajar en listas y cola), eliminar y más.
**Listas** arregladas (abrían y se cerraban solas): ahora se abren, renombran, duplican, reordenan y eliminan.
**Álbumes**: los textos ya no se tapan con esquinas redondeadas.
**Ajustes** en 9 menús: Apariencia, Navegación (ordenar/ocultar pestañas), Biblioteca, Reproductor y audio, Descargas (incluye elegir carpeta y "mostrar opciones al tocar ♥"), Streaming y caché, Recomendaciones, Notificación y segundo plano, Mantenimiento (espacio, motor, copia de seguridad).
**Menos espacio**: calidad de música Original (M4A ~4 MB), Ahorro (MP3 96k) o Mínimo (MP3 64k); video 720p por defecto; portadas de ~20 KB compartidas entre canciones del mismo álbum; APK solo ARM.

## Cómo configurar la caché (Ajustes → Streaming y caché)
- **Tamaño máximo**: 64 MB a 2 GB (recomendado 256 MB ≈ 60 canciones). Cuando se llena, borra lo más viejo. El cambio se aplica al reiniciar la app.
- **Precargar la siguiente canción**: déjalo activado para saltar al instante (gasta ~0,4 MB por canción).
- **Calidad del streaming → Baja**: ahorra datos y espacio de caché.
- **Borrar caché de audio / de imágenes**: libera espacio cuando quieras (no toca tus canciones guardadas).
- La caché vive en la carpeta de caché de Android: el sistema también puede limpiarla si falta espacio.
- Las canciones **guardadas con ♥** no dependen de la caché: son archivos reales en tu biblioteca.

## Carpeta de descargas
Ajustes → Descargas → Carpeta de descargas. Se guarda en `Musica/<Artista>/` y `Videos/` dentro de la carpeta elegida (elegí una subcarpeta, no la raíz). Por defecto usa la carpeta de la app (se borra al desinstalar).

## Notificación
Si no se ve el control de reproducción: Ajustes → Notificación y segundo plano → permiso de notificaciones, y en "Ajustes del canal Reproducción" activá mostrar en pantalla de bloqueo. En Optimización de batería elegí "Sin restricciones".

## Si algo falla
YouTube cambia seguido. Ajustes → Mantenimiento → *Actualizar ahora*. La búsqueda/streaming rápidos usan la API interna de YouTube; si dejara de responder, la app cae a yt-dlp (más lento) y las versiones de cliente se cambian en `data/InnerTube.kt`.
Descargar de YouTube va contra sus Términos de Servicio: usalo con contenido propio o de licencia libre. No se puede publicar en Google Play (instalación por APK).


## Novedades v4
- **Canciones que se trababan**: el reproductor ahora detecta el error o una carga que no avanza (12 s) y reintenta solo: 1.º con otra URL, 2.º con yt-dlp y la caché de esa canción limpia, 3.º pasa a la siguiente. Ya no se queda "cargando" para siempre.
- **Biblioteca estilo Spotify**: Playlists (con Favoritas fija arriba), Álbumes, Descargadas y Videos. Las playlists pueden tener canciones de la nube y descargadas mezcladas.
  - Check azul en cada canción descargada y en la playlist completa ("Descargada"); en el detalle ves "X de N descargadas" y el botón para bajar las que faltan.
  - Si una canción ya está descargada, suena el archivo local (no gasta datos).
- **♥ como Spotify**: toque = Favoritas (configurable: elegir playlist, descargar o descargar con opciones). Mantener apretado = elegir playlist. También hay ♥ en la notificación.
- **Reordenar con ≡**: playlists, canciones de una playlist y cola.
- **Cola infinita** (con límite configurable) y **aleatorio que mezcla las siguientes y deja la actual**.
- **Importar canciones de una carpeta** (usar donde están, sin copiar, o mover a la app).
- **Pestaña YouTube**: en un álbum o playlist aparece "Álbum / lista completa" para bajar todo.
- **Tocar la pestaña activa** vuelve atrás o sube al principio.
- Muchos ajustes nuevos (cola, ♥, streaming WiFi/datos, precarga, descargas, recomendaciones, biblioteca).
- La base de datos se actualiza sola (v3→v4): tus listas y favoritas se conservan.

## Compilar sin Android Studio (GitHub Actions)
Subí el proyecto a un repositorio de GitHub (con la carpeta `.github`), andá a Actions → "Compilar APK" → Run workflow y bajá el APK de "Artifacts".


## Novedades v5
**Reproductor nuevo (es una pestaña)**: a todo el ancho, con el fondo del color de la portada, ♥ y botón de descarga (flecha → rueda → check azul) como Spotify, y debajo una **tarjeta de letra**. Tocar el artista o el álbum abre su pestaña si lo tenés en tu biblioteca. El mini reproductor te lleva a esta pestaña. Menú ⋮ con información, editar, listas, compartir y "No me gusta".
**Letras**: solo se buscan cuando tocás *Buscar letra* (LRCLIB). Se pueden **editar** o escribir a mano. En Ajustes → Letras: *Buscar la letra de todas mis canciones* (en segundo plano), tamaño y resaltado de la línea sincronizada.
**Datos que faltan** (álbum, año, género, n.º de pista, sello): primero se lee la **descripción de YouTube** (temas oficiales) y solo si falta algo se busca por título + artista (iTunes y, para el álbum, YouTube Music). Se hace al descargar, desde Editar → *Buscar datos que faltan* y en Ajustes → Datos de las canciones (todas). Nunca pisa lo que ya cargaste.
**Información (i)**: duración, velocidad de bits, frecuencia, profundidad de bits, formato, codificación, canales, tamaño, fecha en que se agregó, fecha de modificación, última reproducción y veces reproducida. **Editar** todos los campos, cambiar la portada y guardarla en la galería.
**Pestañas**: Recomendaciones (antes Inicio), Buscar, Biblioteca (todas las canciones), Álbumes, Artistas, Listas de reproducción, Videos, Reproductor, Descargas y Ajustes. **Deslizá hacia los costados** para cambiar de pestaña (se puede apagar). En Ajustes → Navegación podés pasar al **menú tradicional** (una sola pestaña Biblioteca con secciones adentro).
**Álbumes** unificados (descargados + los de canciones guardadas en listas) con **check azul** si están completos; en el detalle, *Descargar las que faltan*.
**Biblioteca**: ordená por título, artista, álbum, fecha, duración, reproducciones, última vez, año, tamaño o aleatorio; ascendente/descendente; números y símbolos al principio, al final o mezclados; botón **Aleatorio** que arranca al instante.
**Listas del sistema** (no se borran): Todas las canciones, Favoritas, Agregadas recientemente, Reproducidas recientemente, Más reproducidas y No reproducidas, con la duración total. Se calculan con lo que escuchás en la app. *Más reproducidas* tiene filtro Esta semana / Este mes / Siempre y un botón blanco de **compartir** que arma carteles de resumen (se pueden guardar en la galería o compartir) del período elegido.
**Cola**: pantalla completa, arrastrá ≡ para ordenar (ahora sigue bien al dedo y se desplaza sola) y **deslizá ≡ hacia un costado para quitarla**. En una lista de reproducción, deslizar o "Quitar de esta lista" pregunta *¿Eliminar de la lista?* Sí/No. Aparece una rueda mientras carga más canciones.
**Selección múltiple**: mantené apretada una canción (o ⋮ → Seleccionar varias): reproducir, a continuación, cola, agregar a lista, ♥, descargar las que faltan, quitar de la lista, eliminar archivos o quitar de la biblioteca.
**Eliminar canciones**: ya no se cierra la app y pasa a la siguiente. Descargada → se borra el archivo; guardada en la nube → solo sale de las listas. Nuevas acciones **No me gusta** y **No recomendar a este artista** (se administran en Ajustes → Recomendaciones).
**Radio**: el botón de radio ya no reinicia la canción que está sonando.
**Búsqueda**: *Canciones* ordenada por relevancia (versiones en vivo, remix y karaoke al final salvo que las pidas); si buscás un álbum aparece completo y en orden primero.
**Recuerda dónde quedaste**: cola, canción, minuto, repetir y aleatorio al cerrar la app.
**Widgets** chico y grande con **transparencia** ajustable (Ajustes → Widgets).
**Más velocidad**: buffers más chicos para arrancar antes, precarga de las 2 canciones siguientes, cálculos pesados fuera del hilo principal.
**Ajustes** reordenados: Apariencia, Navegación, Biblioteca, Listas del sistema, Me gusta y descargadas, Reproductor, Letras, Datos de las canciones, Cola, Descargas, Streaming, Recomendaciones, Widgets, Notificación y Mantenimiento.
La base de datos se actualiza sola (v4→v5) y conserva tus listas y favoritas.
