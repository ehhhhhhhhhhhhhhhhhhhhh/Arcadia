# Arcadia 6.4.0

**No se compiló ni se probó en un celular** (en este entorno no hay Android SDK ni acceso a YouTube); pasan las 469 pruebas JVM y las verificaciones estáticas. Las pruebas de dispositivo están listadas al final.

## Motores (Ajustes → Audio en la nube y caché → Motor de búsqueda y audio)
- **Only YouTube-DLP (predeterminado en instalaciones nuevas)**: yt-dlp busca y obtiene el audio; InnerTube no se usa para reproducir. Si un método falla, prueba los alternativos de yt-dlp (cliente alternativo, formato compatible) uno tras otro, nunca a la vez. Los álbumes y artistas se piden después (solo con perfiles de artista activos).
- **InnerTube primero**: el método rápido de siempre; si no encuentra o no sirve, yt-dlp de respaldo. Un corte de internet no cambia de motor: espera y reintenta.
- **Carrera simultánea**: los dos a la vez; gana el primero con una fuente validada y el otro se corta de verdad (proceso, turno y conexión). Avisa de que gasta más.
- Las instalaciones existentes conservan «carrera» (no se pisan sus ajustes); se puede cambiar en Ajustes.
- yt-dlp pasa a la biblioteca 0.18.1 (trae el runtime JavaScript QuickJS que YouTube exige; con 0.17.x la extracción tardaba 18–25 s o fallaba).

## Cortes y precarga
- Causa del corte a los ~25 s: la precarga solo guardaba la cabecera y, al agotarla, el reproductor necesitaba una URL que aún no existía (yt-dlp tarda); además las resoluciones canceladas contaban como fallos y apagaban yt-dlp hasta 1 h.
- Precarga inteligente (predeterminada): 25 s como objetivo inicial, nunca como límite; el reproductor sigue pidiendo y guardando la canción entera (buffer de 4 a 8 min con datos normales) en la misma caché y con la misma clave.
- Precargar canción completa: opcional; solo con espacio, batería y datos permitidos; nunca se marca completa sin verificar.
- La canción actual manda: cambiar de canción cancela la precarga y las extracciones adelantadas; la precarga nunca lanza yt-dlp.
- Recuperación: clasificación central de errores (13 tipos), URL nueva con la posición conservada, otro formato si es incompatible, caché limpiada solo si está corrompida, guarda contra mezclar formatos en la caché.
- Diagnóstico: tiempos de búsqueda, extracción, validación, reproductor listo, primer sonido, bytes de red/caché, reintentos y recuperaciones (sin URLs ni tokens) en el informe de Ajustes.

## Sin cambios
`applicationId`/namespace, base de datos Room (sin migración nueva), firma y actualizador intactos.

## Pruebas que faltan en un dispositivo
100 canciones seguidas · 2 h con pantalla apagada · Wi-Fi ↔ datos · URL vencida en medio de una canción · cortar y recuperar la red · adelantar/retroceder · los tres motores con YouTube real · confirmar que yt-dlp 0.18.1 usa QuickJS (tiempos de extracción) · que los nombres de cliente alternativo (`visionos`, `tv_simply`) existan en el yt-dlp instalado.
