# AuraCine Bot / Bot Centinela

Panel Android para conectar y administrar un bot de Discord desde teléfonos, tablets y Android TV. La interfaz para TV usa un menú lateral, controles grandes, áreas enfocables y navegación con el mando D-pad.

## Compatibilidad

- Android 8.0 (API 26) o posterior.
- Android TV / Google TV: declara Leanback, pantalla táctil opcional, categoría LEANBACK_LAUNCHER y banner de TV.
- Android móvil/tablet: navegación inferior y controles táctiles.
- En TV, la navegación se realiza con las flechas y el botón OK del control remoto.

## Funciones incluidas

- Validación del token contra Discord y almacenamiento local cifrado con AndroidX Security Crypto.
- Conexión al Discord Gateway v10, heartbeat, reconexión automática y conteo de servidores.
- Panel de estado: nombre, estado, latencia y servidores.
- Enlace de invitación OAuth2 generado con el ID real del bot validado.
- Registro de comandos slash: /ping, /estado, /uptime, /ayuda, /servidor, /invitar, /ticket, /cerrar-ticket y /anunciar.
- /ticket: crea un canal privado para el miembro y el bot.
- /cerrar-ticket: elimina únicamente canales cuyo nombre empiece por ticket-.
- /anunciar: publica en el canal actual y requiere Administrar servidor.
- Panel para publicar anuncios escribiendo el ID del canal y el mensaje.
- Registro de actividad local.
- Arranque tras reinicio, ajustes de batería y notificación persistente con acciones de reconectar/detener.

## Primer uso

1. Crea la aplicación y el usuario bot en Discord Developer Portal.
2. Abre la app, pega el token del bot en Inicio y pulsa Validar y guardar token.
3. En Invitar, copia el enlace OAuth2 y ábrelo para añadir el bot al servidor.
4. Acepta los permisos. Para tickets, el bot requiere Administrar canales; para anuncios, Ver canal y Enviar mensajes.
5. En Funciones, pulsa Registrar comandos slash.
6. Prueba /ping, /estado, /uptime, /ayuda y /ticket.

El enlace usa scopes bot y applications.commands, y permisos para ver canales, enviar mensajes, administrar canales, insertar enlaces y leer el historial. No solicita Administrador.

## Anuncios desde el panel

Activa Modo desarrollador en Discord, copia el ID del canal, introdúcelo en Funciones, escribe el mensaje y publícalo. No se activan menciones masivas automáticamente.

## Compilar

Se usa Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.9 y Java 17.

Ejecuta: gradle :app:assembleDebug --no-daemon

El APK se genera en app/build/outputs/apk/debug/app-debug.apk. GitHub Actions compila automáticamente al hacer push a main y publica el APK en Releases.

## Seguridad y límites

- El token se almacena cifrado en el dispositivo. No lo compartas ni lo subas al repositorio.
- Si el token se filtra, revócalo y crea otro en Developer Portal.
- La app ejecuta el Gateway desde el propio Android TV/teléfono. No garantiza disponibilidad 24/7: Android, el fabricante, la suspensión del TV, la batería o la red pueden detener el proceso.
- Para disponibilidad 24/7 real, ejecuta el bot en un hosting permanente; la app puede usarse como panel de control.
- Los comandos slash globales pueden tardar en aparecer después de registrarlos.
- No se habilitan intents privilegiados ni lectura general de mensajes.
- El catálogo en directo, encuestas, eventos programados, roles automáticos y sincronización con la web no están implementados todavía; requieren integrar el backend de AuraCine.
