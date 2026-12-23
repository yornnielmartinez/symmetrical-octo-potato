# Bot Centinela

Aplicación Android para mantener una conexión de un bot de Discord desde un teléfono Android y supervisar su estado.

> **Alcance de esta versión:** la aplicación valida y almacena el token de forma cifrada, conecta con el Gateway de Discord y muestra el nombre, la latencia y la cantidad de servidores. Esta versión todavía no implementa comandos slash, moderación, tickets, mensajes automáticos ni la integración de AuraCine.

## Requisitos

- Android 8.0 (API 26) o posterior.
- Un bot creado en [Discord Developer Portal](https://discord.com/developers/applications).
- Token del bot. No compartas este token ni lo publiques en el repositorio.

## Instalar y usar

1. Descarga el APK desde la sección **Releases** de este repositorio.
2. Instálalo en tu teléfono Android.
3. En Discord Developer Portal, crea una aplicación y agrega un usuario bot.
4. Copia el token del bot y pégalo en Bot Centinela. La app comprueba el token con Discord y lo guarda usando AndroidX Security Crypto.
5. Pulsa **Encender bot**.
6. Permite las notificaciones y, si Android limita el proceso, revisa los ajustes de batería del dispositivo.

La opción **Iniciar con el teléfono** solicita iniciar la conexión después de reiniciar el dispositivo. Su funcionamiento depende de las restricciones del fabricante y de la versión de Android.

## Compilar

El proyecto usa Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.9 y Java 17.

Con Gradle 8.9 instalado y Android SDK 35 configurado:

```bash
gradle :app:assembleDebug --no-daemon
```

El APK de depuración se genera en:

```
app/build/outputs/apk/debug/app-debug.apk
```

También hay un workflow de GitHub Actions que compila el APK al hacer push a `main` o `master`, al ejecutar el workflow manualmente y en pull requests. Los pushes a la rama principal publican el APK en **Releases**.

## Permisos y seguridad

- El token se almacena en preferencias cifradas del dispositivo; no se escribe en el código fuente.
- El token se envía únicamente a los endpoints de Discord necesarios para validar y conectar el bot.
- No pegues tokens en Issues, Pull Requests, capturas ni logs públicos. Si un token se expone, revócalo y genera uno nuevo en Discord Developer Portal.
- La app necesita conexión a Internet y usa un servicio en primer plano para mantener la conexión mientras Android lo permita.

## Limitaciones importantes

- Un teléfono no equivale a un hosting 24/7: Android, el fabricante, la batería, la red o el sistema pueden detener el proceso.
- Esta app no es un bot de comandos completo ni un servicio en la nube.
- La conexión actual solicita únicamente el intent `GUILDS` y procesa eventos básicos de conexión. Para comandos, mensajes, tickets, notificaciones de catálogo y OAuth2 de AuraCine habrá que desarrollar e integrar esas funciones en una siguiente etapa.
