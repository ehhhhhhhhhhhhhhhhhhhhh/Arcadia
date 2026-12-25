# Arcadia (Android) — v6.4.0

Reproductor y biblioteca musical para Android (Kotlin + Jetpack Compose), evolución de **Biblioteca YT**. Escuchás en la nube, descargás, y manejás tu biblioteca con álbumes completos, artistas, radios, importación desde Spotify, resumen anual (Arcadia Froom) y widgets, con prioridad en **ahorrar datos y batería**.

`applicationId`: `com.bibliotecayt` (sin cambios: se instala **encima** de la versión anterior sin perder nada).

## Cómo compilarla
1. Android Studio (Ladybug o más nuevo), JDK 17. File > Open > carpeta `BibliotecaYT` y esperar el Gradle Sync.
2. Probar con la variante **release** (Build Variants > release); la debug es mucho más lenta.
3. Windows: no pongas el proyecto dentro de OneDrive (da "Unable to delete directory"). Usá por ejemplo `C:\Proyectos\BibliotecaYT`.
4. Pruebas (469, de la lógica pura): en el panel Gradle de Android Studio, Tasks > verification > `testDebugUnitTest`.
5. Versión y repositorio de actualizaciones: `version.properties`. Publicación y firma: `docs/ACTUALIZACIONES.md` (**leé primero la sección de la clave de firma**).

> Esta versión **no pudo compilarse ni probarse en un dispositivo** donde se desarrolló (sin Android SDK). Si el primer *Sync/Build* marca un error, `docs/PROGRESO.md` lista los archivos con más riesgo.

## Antes de actualizar
- Instalá **encima** de la versión anterior. Si Android te pide desinstalar (firma distinta), **hacé primero una copia de seguridad** (Ajustes → Mantenimiento) fuera de la carpeta de la app: al desinstalar se borra todo lo que está dentro de ella, incluidas las canciones descargadas.

## Qué trae
Búsqueda inteligente · álbumes completos y en orden real · portadas con editor · artistas y discografías · radios (artista, similares, descubrir) · índice A-Z y orden manual · tres diseños de navegación · buscador de ajustes · fondo del reproductor sin saltos · cola con arrastre fluido · información técnica del audio · duplicados con revisión · copias de seguridad v3 · importación de Spotify · modos de consumo (Normal, Ultra rendimiento, Ahorro, Ultra ahorro) con contador de datos · privacidad · Arcadia Froom (historias y MP4 vertical) · cuatro widgets personalizables.

Las ampliaciones grandes de interfaz vienen **apagadas** y se activan en Ajustes.

## Documentación (`docs/`)
- `AUDITORIA.md` — cada punto de la especificación: qué se hizo, dónde, cómo se verificó y qué falta.
- `PROGRESO.md` — registro de lo hecho y lo pendiente.
- `CHANGELOG.md` — cambios respecto a la v5.
- `PRUEBAS.md` — qué se probó y qué no.
- `HISTORIAL_v3-v5.md` — README de las versiones anteriores.
- `arcadia_logo_original.png`, `arcadia_icono_512.png` — logo.

## Privacidad
La biblioteca local funciona sin conexión. Las conexiones externas (YouTube Music, LRCLIB, iTunes, GitHub) son opcionales y se explican y se apagan en Ajustes → Privacidad.
