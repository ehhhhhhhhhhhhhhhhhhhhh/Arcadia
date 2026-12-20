# Dispositivos externos — qué hace Arcadia y qué no

**Funciona hoy (usa el sistema, sin SDK extra):**
- Auriculares y parlantes Bluetooth, USB y por cable: el audio sale por donde Android lo mande. Se pausa al desenchufar (ajuste existente).
- Botón de salida de audio en el reproductor: lista lo conectado y abre los paneles del sistema (cambiar salida, Bluetooth, transmitir pantalla/TV).

**No implementado (y por qué):**
- **Chromecast / Google Cast, Nest**: requiere el SDK de Cast y un receptor. Además los enlaces de audio de YouTube expiran y quedan atados a la red/IP del teléfono; un receptor externo puede rechazarlos. Hace falta decidir si se usa un receptor propio o el predeterminado, y probarlo con hardware real.
- **Alexa**: necesita una skill y servidor propios (certificación de Amazon).
- **DLNA/UPnP**: requiere una librería de descubrimiento y servir el audio por la red local.

Ninguna integración no oficial. No se declara compatibilidad con nada que no se haya probado en un dispositivo real.
