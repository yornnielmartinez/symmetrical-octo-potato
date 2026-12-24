package com.botcentinela

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private enum class AppPage(val title: String, val glyph: String) {
    HOME("Inicio", "⌂"), FEATURES("Funciones", "⚙"), INVITE("Invitar", "＋"), SETTINGS("Ajustes", "☷"), LOGS("Actividad", "≋")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        val store = Store(this)
        Bot.state.value = Bot.state.value.copy(name = store.botName, botId = store.botId)
        if (store.wanted) BotService.start(this)
        setContent {
            val colors = darkColorScheme(
                primary = Color(0xFF91A4FF), onPrimary = Color(0xFF111733), secondary = Color(0xFF43D6B0),
                background = Color(0xFF101426), surface = Color(0xFF1B2340), surfaceVariant = Color(0xFF273353),
                onSurface = Color(0xFFF4F6FF), onSurfaceVariant = Color(0xFFBAC4E2)
            )
            MaterialTheme(colorScheme = colors) { Surface(Modifier.fillMaxSize(), color = colors.background) { Screen(store) } }
        }
    }

    @Composable
    private fun Screen(store: Store) {
        val state by Bot.state.collectAsState()
        val logs by Bot.logs.collectAsState()
        val scope = rememberCoroutineScope()
        var page by remember { mutableStateOf(AppPage.HOME) }
        var token by remember { mutableStateOf("") }
        var reveal by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        var boot by remember { mutableStateOf(store.boot) }
        var channelId by remember { mutableStateOf(store.announcementChannelId) }
        var announcement by remember { mutableStateOf("") }
        var commandCount by remember { mutableIntStateOf(0) }
        var saved by remember { mutableStateOf(store.token.isNotBlank()) }
        val invite = remember(store.botId) { if (store.botId.isBlank()) "" else DiscordApi.inviteUrl(store.botId) }
        val configuration = androidx.compose.ui.platform.LocalConfiguration.current
        val tv = configuration.screenWidthDp >= 760 || packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

        val connect: () -> Unit = {
            busy = true; message = "Comprobando token con Discord…"
            scope.launch {
                runCatching { DiscordApi.verifyToken(token.trim()) }
                    .onSuccess { identity ->
                        store.token = token.trim(); store.botId = identity.id; store.botName = identity.username
                        Bot.state.value = Bot.state.value.copy(name = identity.username, botId = identity.id)
                        token = ""; saved = true; message = "Bot vinculado: ${identity.username}"
                        Bot.log("CUENTA", "Token validado para ${identity.username}")
                    }
                    .onFailure { message = it.message ?: "No se pudo validar el token." }
                busy = false
            }
        }
        val toggle: () -> Unit = {
            if (state.status == Status.STOPPED) { store.wanted = true; BotService.start(this) } else BotService.stop(this)
        }
        val clear: () -> Unit = {
            BotService.stop(this); store.token = ""; store.botId = ""; store.botName = ""
            saved = false; message = "Token eliminado del dispositivo."
        }
        val register: () -> Unit = {
            busy = true; message = "Registrando comandos…"
            scope.launch {
                runCatching { DiscordApi.registerCommands(store.token, store.botId) }
                    .onSuccess { commandCount = it; message = "$" + "it comandos registrados en Discord."; Bot.log("COMANDOS", "$" + "it comandos registrados desde el panel") }
                    .onFailure { message = it.message ?: "No se pudieron registrar los comandos." }
                busy = false
            }
        }
        val publish: () -> Unit = {
            busy = true; message = "Publicando anuncio…"
            scope.launch {
                runCatching { DiscordApi.sendMessage(store.token, channelId.trim(), announcement.trim()) }
                    .onSuccess { message = "Anuncio publicado."; Bot.log("ANUNCIO", "Publicado en canal ${channelId.trim()}"); announcement = "" }
                    .onFailure { message = it.message ?: "No se pudo publicar el anuncio." }
                busy = false
            }
        }

        if (tv) {
            Row(Modifier.fillMaxSize().padding(22.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                NavigationRail(containerColor = Color(0xFF171E36), modifier = Modifier.width(118.dp).fillMaxHeight()) {
                    Text("AURACINE", Modifier.padding(vertical = 18.dp), fontSize = 11.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.secondary)
                    AppPage.entries.forEach { p ->
                        NavigationRailItem(selected = page == p, onClick = { page = p },
                            icon = { Text(p.glyph, fontSize = 23.sp) }, label = { Text(p.title, fontSize = 12.sp) }, alwaysShowLabel = true)
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    PageBody(
                        page, store, state, logs, saved, token, reveal, busy, message, boot, invite, channelId, announcement, commandCount,
                        Modifier.fillMaxSize(), onPage = { page = it }, onToken = { token = it }, onReveal = { reveal = !reveal },
                        onConnect = connect, onToggle = toggle, onClear = clear, onBoot = { boot = it; store.boot = it },
                        onBattery = { openBatterySettings() }, onCopyInvite = { copy(invite) }, onOpenInvite = { openUrl(invite) },
                        onRegister = register, onChannel = { channelId = it; store.announcementChannelId = it },
                        onAnnouncement = { announcement = it }, onPublish = publish, tvMode = true
                    )
                }
            }
        } else {
            Scaffold(bottomBar = {
                NavigationBar(containerColor = Color(0xFF171E36)) {
                    AppPage.entries.forEach { p ->
                        NavigationBarItem(selected = page == p, onClick = { page = p },
                            icon = { Text(p.glyph, fontSize = 19.sp) }, label = { Text(p.title, fontSize = 10.sp) }, alwaysShowLabel = true)
                    }
                }
            }) { padding ->
                PageBody(
                    page, store, state, logs, saved, token, reveal, busy, message, boot, invite, channelId, announcement, commandCount,
                    Modifier.fillMaxSize().padding(padding), onPage = { page = it }, onToken = { token = it }, onReveal = { reveal = !reveal },
                    onConnect = connect, onToggle = toggle, onClear = clear, onBoot = { boot = it; store.boot = it },
                    onBattery = { openBatterySettings() }, onCopyInvite = { copy(invite) }, onOpenInvite = { openUrl(invite) },
                    onRegister = register, onChannel = { channelId = it; store.announcementChannelId = it },
                    onAnnouncement = { announcement = it }, onPublish = publish, tvMode = false
                )
            }
        }
    }

    @Composable
    private fun PageBody(
        page: AppPage, store: Store, state: BotState, logs: List<String>, saved: Boolean, token: String,
        reveal: Boolean, busy: Boolean, message: String, boot: Boolean, invite: String,
        channelId: String, announcement: String, commandCount: Int, modifier: Modifier,
        onPage: (AppPage) -> Unit, onToken: (String) -> Unit, onReveal: () -> Unit,
        onConnect: () -> Unit, onToggle: () -> Unit, onClear: () -> Unit, onBoot: (Boolean) -> Unit,
        onBattery: () -> Unit, onCopyInvite: () -> Unit, onOpenInvite: () -> Unit,
        onRegister: () -> Unit, onChannel: (String) -> Unit, onAnnouncement: (String) -> Unit, onPublish: () -> Unit,
        tvMode: Boolean
    ) {
        Column(modifier.fillMaxSize().widthIn(max = 1120.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp).focusGroup(),
            verticalArrangement = Arrangement.spacedBy(17.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("AURACINE · BOT CENTINELA", color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                Text(page.title, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text("Panel de control de Discord · TV y móvil", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
            when (page) {
                AppPage.HOME -> {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        Beacon(state.status, Modifier.size(if (tvMode) 116.dp else 92.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(state.status.label, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                            Text(state.name.ifBlank { store.botName.ifBlank { "Bot sin vincular" } }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${state.guilds} servidores · ${state.ping} ms", color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                    if (state.error.isNotBlank()) InfoCard("Error de conexión", state.error)
                    if (!saved) {
                        InfoCard("Conecta tu bot", "Pega el token creado en Discord Developer Portal. Se guarda cifrado en este dispositivo.")
                        OutlinedTextField(token, onToken, Modifier.fillMaxWidth(), label = { Text("Token del bot") }, singleLine = true,
                            visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = { TextButton(onReveal) { Text(if (reveal) "Ocultar" else "Ver") } })
                        TvButton("Validar y guardar token", enabled = token.isNotBlank() && !busy, onClick = onConnect, modifier = Modifier.fillMaxWidth())
                    } else {
                        TvButton(if (state.status == Status.STOPPED) "ENCENDER BOT" else "DETENER BOT", onClick = onToggle,
                            modifier = Modifier.fillMaxWidth().height(62.dp), danger = state.status != Status.STOPPED)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricCard("SERVIDORES", state.guilds.toString(), Modifier.weight(1f))
                            MetricCard("LATENCIA", "${state.ping} ms", Modifier.weight(1f))
                            MetricCard("ESTADO", if (state.status == Status.ONLINE) "OK" else "…", Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvButton("Enlace para invitar", onClick = onOpenInvite, modifier = Modifier.weight(1f))
                            TvButton("Ver funciones", onClick = { onPage(AppPage.FEATURES) }, modifier = Modifier.weight(1f), outlined = true)
                        }
                    }
                    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.secondary)
                    InfoCard("Disponibilidad", "Esta app mantiene la conexión mientras Android TV no cierre el proceso. Para funcionamiento 24/7 real, usa un hosting permanente.")
                }
                AppPage.FEATURES -> {
                    InfoCard("Comandos slash", "Registra estas órdenes para que aparezcan en el menú / de Discord.")
                    listOf(
                        "/ping" to "Latencia del bot", "/ayuda" to "Lista de comandos", "/estado" to "Estado y servidores",
                        "/uptime" to "Tiempo conectado", "/servidor" to "ID del servidor", "/invitar" to "Enlace OAuth2",
                        "/ticket" to "Canal privado de soporte", "/cerrar-ticket" to "Cerrar un canal ticket-...",
                        "/anunciar" to "Publicar (requiere Administrar servidor)"
                    ).forEach { (cmd, description) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(cmd, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold, modifier = Modifier.width(170.dp))
                            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    TvButton("Registrar comandos slash", enabled = saved && !busy, onClick = onRegister, modifier = Modifier.fillMaxWidth())
                    if (commandCount > 0) Text("Último registro: $commandCount comandos", color = MaterialTheme.colorScheme.secondary)
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    Text("Publicar anuncio", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(channelId, onChannel, Modifier.fillMaxWidth(), label = { Text("ID del canal de Discord") }, singleLine = true,
                        supportingText = { Text("Activa Modo desarrollador y copia el ID del canal en Discord.") })
                    OutlinedTextField(announcement, onAnnouncement, Modifier.fillMaxWidth().heightIn(min = 110.dp),
                        label = { Text("Mensaje") }, minLines = 3, maxLines = 6)
                    TvButton("Publicar anuncio", enabled = saved && !busy && channelId.isNotBlank() && announcement.isNotBlank(),
                        onClick = onPublish, modifier = Modifier.fillMaxWidth())
                    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.secondary)
                    Text("El bot necesita Ver canal y Enviar mensajes. No menciona @everyone automáticamente.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    InfoCard("Próximas integraciones", "Catálogo AuraCine en vivo, encuestas, eventos programados, roles automáticos y sincronización con la web necesitan conectar el backend de AuraCine.")
                }
                AppPage.INVITE -> {
                    Text("Enlace de invitación OAuth2", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    InfoCard("Invita AuraCine Bot", "El enlace usa el ID auténtico del bot validado y solicita los scopes bot y applications.commands.")
                    if (invite.isNotBlank()) {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(16.dp)) {
                            Text(invite, Modifier.fillMaxWidth().padding(16.dp), fontSize = 13.sp)
                        }
                        TvButton("Copiar enlace", onClick = onCopyInvite, modifier = Modifier.fillMaxWidth())
                        TvButton("Abrir invitación", onClick = onOpenInvite, modifier = Modifier.fillMaxWidth(), outlined = true)
                    } else InfoCard("Primero conecta el bot", "Valida el token en Inicio para generar el enlace de invitación.")
                    Text("Permisos: ver canales, enviar mensajes, administrar canales para tickets, insertar enlaces y leer historial. No solicita Administrador.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                AppPage.SETTINGS -> {
                    InfoCard("Arranque automático", "Intenta reconectar después de reiniciar el dispositivo. Android TV puede limitar procesos y servicios en segundo plano.")
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Iniciar con el dispositivo", Modifier.weight(1f), fontSize = 18.sp)
                        Switch(checked = boot, onCheckedChange = onBoot)
                    }
                    TvButton("Revisar batería y energía", onClick = onBattery, modifier = Modifier.fillMaxWidth(), outlined = true)
                    TvButton("Eliminar token guardado", onClick = onClear, modifier = Modifier.fillMaxWidth(), outlined = true, danger = true)
                    InfoCard("Seguridad", "El token se cifra localmente. Nunca lo compartas ni lo incluyas en capturas o repositorios. Si se filtra, regénéralo en Discord Developer Portal.")
                }
                AppPage.LOGS -> {
                    Text("Actividad reciente", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    if (logs.isEmpty()) InfoCard("Sin actividad", "Los eventos de conexión, comandos y errores aparecerán aquí.")
                    logs.asReversed().take(120).forEach { line ->
                        Text(line, Modifier.fillMaxWidth().padding(vertical = 3.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }

    @Composable private fun InfoCard(title: String, body: String) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp), tonalElevation = 2.dp) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
        }
    }

    @Composable private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
        Surface(modifier, color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                Text(value, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    @Composable private fun TvButton(
        title: String, enabled: Boolean = true, onClick: () -> Unit, modifier: Modifier = Modifier,
        outlined: Boolean = false, danger: Boolean = false
    ) {
        val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        if (outlined) OutlinedButton(onClick, modifier = modifier.heightIn(min = 56.dp), enabled = enabled, shape = RoundedCornerShape(14.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        } else Button(onClick, modifier = modifier.heightIn(min = 56.dp), enabled = enabled, shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = color)) { Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }

    @Composable private fun Beacon(status: Status, modifier: Modifier = Modifier.size(200.dp)) {
        val color by animateColorAsState(when (status) {
            Status.ONLINE -> Color(0xFF43D6B0); Status.CONNECTING -> Color(0xFFFFC65C); Status.STOPPED -> Color(0xFF8490AC)
        }, tween(600), label = "status-color")
        val wave by rememberInfiniteTransition(label = "beacon").animateFloat(0f, 1f,
            infiniteRepeatable(tween(if (status == Status.ONLINE) 2300 else 1200, easing = LinearEasing)), label = "wave")
        Canvas(modifier) {
            val radius = size.minDimension / 2
            if (status != Status.STOPPED) repeat(3) { i ->
                val t = (wave + i / 3f) % 1f
                drawCircle(color.copy(alpha = 1f - t), radius * (0.35f + 0.62f * t), style = Stroke(3.dp.toPx()))
            }
            drawCircle(color.copy(alpha = 0.2f), radius * 0.38f)
            drawCircle(color, radius * 0.26f)
        }
    }

    private fun copy(value: String) {
        if (value.isNotBlank()) getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("Enlace AuraCine Bot", value))
    }
    private fun openUrl(value: String) {
        if (value.isNotBlank()) runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(value))) }
    }
    private fun openBatterySettings() {
        runCatching { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } }
    }
}
