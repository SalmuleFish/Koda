<p align="center">
  <img src="icon.svg" width="110" alt="Koda logo"/>
</p>

<h1 align="center">Koda (Personal Build)</h1>

<p align="center">
  <b>Reproductor de música y video para Android, enfocado en privacidad y uso personal.</b>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-green?style=for-the-badge&logo=android" alt="Android 8.0+"/>
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-purple?style=for-the-badge&logo=kotlin" alt="Kotlin and Jetpack Compose"/>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-8B4513?style=for-the-badge" alt="GPL-3.0"/></a>
</p>

Este es un **fork personal** mantenido por **[SalmuleFish](https://github.com/SalmuleFish)** para uso propio, amigos y familiares (sin soporte oficial), basado en el proyecto original [Ivorisnoob/Koda](https://github.com/Ivorisnoob/Koda).

---

## Qué incluye esta versión

### Seguridad y privacidad
- **Tráfico 100% cifrado:** Se bloquea cualquier conexión sin cifrar y se confía únicamente en certificados del sistema.
- **Sin copias en la nube:** Desactivado el respaldo automático de Android y la transferencia por dispositivo para mantener historiales y preferencias solo en el teléfono.
- **Menos permisos y exposición:** Eliminado el permiso de acceso total a archivos y la visibilidad hacia apps externas innecesarias.
- **Sesión más limpia:** Al iniciar sesión con cuenta, las cookies temporales del navegador interno se borran al instante tras guardarse cifradas.
- **Sin conexiones automáticas en segundo plano:** Letras remotas desactivadas por defecto (y limitadas únicamente a LRCLIB si se activan), sin búsqueda automática de actualizaciones ni registro de logs en compilaciones de lanzamiento.

### Privacidad mejorada (Experimental)
Nuevo apartado en **Ajustes** con controles opcionales que puedes activar o desactivar cuando quieras:
- **Compatibilidad con VPN y Cloudflare WARP:** Conmutación adaptable IPv4/IPv6, respaldo DNS de red activa y tiempos de espera ampliados en feeds, reproducción, imágenes y descargas para evitar cuelgues en túneles VPN.
- **Forzar HTTP/1.1:** Desactiva la multiplexación HTTP/2 en las peticiones a YouTube cuando una VPN o túnel WARP bloquea conexiones persistentes.
- **Solo Wi-Fi (bloquear datos móviles):** Bloquea todo el tráfico de red sobre datos móviles (con o sin WARP) manteniendo compatibilidad total con Wi-Fi + VPN/WARP.
- **Diagnóstico de conexión y VPN:** Herramienta integrada para comprobar DNS, IPv4, IPv6 y HTTP/1.1 frente a HTTP/2 en tiempo real.
- **Reinicio de identidad al cambiar de red:** Cierra conexiones anteriores en segundo plano y renueva el identificador anónimo al cambiar entre Wi-Fi, datos móviles o VPN (además de un botón para hacerlo manualmente en cualquier momento).
- **Protección de pantalla:** Bloquea capturas de pantalla y oculta la vista previa en aplicaciones recientes.

### Interfaz e idioma
- **Mini-reproductor flotante movible:** Ventana flotante estilo YouTube con el video arriba y controles debajo que puedes arrastrar libremente por toda la pantalla, fijar en cualquier esquina o deslizar hacia abajo para cerrar.
- **Pistas de audio en español:** Los doblajes de YouTube se solicitan en el idioma del dispositivo y aparecen priorizados justo debajo de la pista original tanto en el reproductor como al descargar.
- **Reproductor de video mejorado:** Controles despejados para que el botón de reproducción no se encime con los capítulos, título más limpio, barra de acciones deslizable sin recortes y mejor aprovechamiento del espacio para *A continuación*.
- **Suscripciones en pantallas angostas:** Fila de filtros deslizable horizontalmente para acceder a todas las opciones sin que se aplasten.
- **Traducción completa al español:** Interfaz, ajustes, mensajes y secciones traducidas al español.

---

## Créditos y licencia

Basado en **[Ivorisnoob/Koda](https://github.com/Ivorisnoob/Koda)**, distribuido bajo la licencia **[GNU General Public License v3.0](LICENSE)**.
