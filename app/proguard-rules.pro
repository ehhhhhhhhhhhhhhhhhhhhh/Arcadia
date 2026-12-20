# Reglas de R8 para evaluar con:  gradle assembleRelease -Pminify=true
# NO se usan por defecto: sin probarlas en un dispositivo no se puede garantizar que nada se rompa.
# Si se activan, probar: reproducir en la nube, descargar (yt-dlp), importar, widgets, restaurar copia, actualizar.

# youtubedl-android: Jackson + reflexión + binarios nativos
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Room (las entidades y DAO se generan con KSP; se conservan por reflexión de SQLite)
-keep class com.bibliotecayt.data.** { *; }

# Servicios, receptores y widgets declarados en el manifiesto
-keep class com.bibliotecayt.player.PlaybackService { *; }
-keep class com.bibliotecayt.download.** { *; }
-keep class com.bibliotecayt.widget.** { *; }

# Media3 / Coil / OkHttp traen sus propias reglas de consumidor
-dontwarn okhttp3.**
-dontwarn org.conscrypt.**
