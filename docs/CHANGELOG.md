# Cambios — de Biblioteca YT v5 a Arcadia 6.0

`applicationId`: `com.bibliotecayt` (sin cambios). `versionCode` 6, `versionName` "6.0". Base de datos: **sin cambios de esquema** (sigue en v6 con la migración 5→6). Todo lo que ya existía en la v5 se conserva; las ampliaciones grandes de interfaz vienen **apagadas** de fábrica.

El detalle de las versiones 3 a 5 está en `HISTORIAL_v3-v5.md`.

## Marca
- Nombre **Arcadia** y textos actualizados; logo nuevo de 5 barras (violeta apagado, gris violáceo y coral sobre fondo noche): ícono adaptativo, monocromo, notificación, pantalla de inicio y widgets.
- Paleta nueva (`ArcadiaPalette`), clara y oscura, con contraste comprobado. Opción de color dinámico del sistema y de acento coral.

## Música y biblioteca
- Búsqueda con puntaje combinado, diferenciando canciones, álbumes y artistas; resultados listos de antemano y reproducción con un toque.
- Álbumes completos: completar a mano o solo, orden real por disco y pista, pantalla de álbum, modos de la biblioteca (guardadas / todas / ambas; con ♥ / escuchados), orden manual.
- Artistas con perfil (foto, biografía, discografía, sencillos, colaboraciones), seguimiento y tres modos.
- Radios inteligentes (artista, similares, descubrir) desde canciones, álbumes y artistas.
- Índice A-Z (rueda / lateral / burbuja) y orden manual de álbumes y listas.
- Editor de portadas (recorte, bordes, ajustes, vista previa, restaurar) por canción o por álbum.
- Información de canciones elegible y datos técnicos del archivo.
- Duplicados con revisión previa y limpieza de almacenamiento segura.
- Importación de listas desde Spotify (archivos exportados y enlace) con revisión de dudosos.
- Recomendaciones configurables (secciones, origen, novedad, frecuencia de actualización).

## Reproductor
- Fondo calculado antes de entrar (suave / inmediato / estático / apagado), origen e intensidad configurables.
- Cola: arrastre sincronizado, sin duplicados ni pérdidas, persistente; abre posicionada en la canción actual.
- Botón "anterior" configurable; vibración global y por sección; gestos de deslizar configurables.
- Velocidad de animaciones configurable (por defecto más rápidas).

## Datos, batería y seguridad
- Capa de red única con reglas por función y por modo de consumo (Normal, Ultra rendimiento, Ahorro, Ultra ahorro); contador de datos móviles y aviso por tope.
- Imágenes pedidas al tamaño con que se muestran; catálogo local de álbumes y artistas.
- Actualización de yt-dlp con verificación SHA-256; validación de enlaces, nombres y rutas; argumentos de procesos externos siempre separados.
- Descargas con validación del archivo, reintentos limitados con esperas progresivas y limpieza.
- Pantalla de privacidad generada desde las mismas reglas de red.
- Copia de seguridad v3 (restaura también v1 y v2) y copia automática opcional.

## Arcadia Froom
- Resumen en historias (semana, mes, mes pasado, año, año pasado, todo), exportación a MP4 vertical y tarjetas, avisos opcionales, historial local exportable y borrable. Antes "Wrapped"; "este mes" ahora es el mes calendario (antes eran los últimos 30 días).

## Widgets
- Cuatro widgets (pequeño, grande, mini, portada) con fondo, esquinas, transparencia, texto y contenido personalizables; sin actualizaciones periódicas.

## Ajustes
- Buscador de ajustes sin conexión, 157 preferencias organizadas por categorías, nombres de pestañas editables.

## Corregido en el camino
- Faltaba `import NetFeature` en `DownloadSheet.kt` (error de compilación seguro, detectado en la revisión estática).
- Íconos `BatterySaver`, `PersonRemove` y `PrivacyTip` reemplazados por íconos que ya compilaban en la v5 (no se podía confirmar que existieran en `material-icons-extended`).
- `okhttp` declarado explícitamente (ya llegaba con Coil) porque lo usa el filtro de imágenes.
- Correcciones de lógica durante el desarrollo (pruebas y relecturas): detección de bordes de portadas, rangos de fechas de Froom, estado del importador de Spotify al reiniciar y filtros de su pantalla de revisión.

## No incluido (ver `AUDITORIA.md`)
Migración de canciones al cambiar de carpeta, firmas GPG de yt-dlp, música de acompañamiento y detalle/reproducción desde las escenas de Froom, audio en el MP4, mediciones de datos/batería.
