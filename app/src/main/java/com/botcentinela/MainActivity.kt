package com.botcentinela

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        val store = Store(this)
        if (store.wanted) BotService.start(this)
        setContent {
            val colors = if (isSystemInDarkTheme())
                darkColorScheme(primary = Color(0xFF9AA8FF), background = Color(0xFF141833), surface = Color(0xFF1E2347))
            else lightColorScheme(primary = Color(0xFF3F4FC4), background = Color(0xFFF3F5FF))
            MaterialTheme(colorScheme = colors) { Surface(Modifier.fillMaxSize(), color = colors.background) { Screen(store) } }
        }
    }

    @Composable
    private fun Screen(store: Store) {
        val s by Bot.state.collectAsState()
        val logs by Bot.logs.collectAsState()
        val scope = rememberCoroutineScope()
        var token by remember { mutableStateOf("") }
        var saved by remember { mutableStateOf(store.token.isNotEmpty()) }
        var show by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        var boot by remember { mutableStateOf(store.boot) }

        LazyColumn(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Beacon(s.status) }
            item {
                AnimatedContent(s.status, label = "estado") { Text(it.label, fontSize = 34.sp, fontWeight = FontWeight.Black) }
            }
            item {
                AnimatedVisibility(s.status == Status.ONLINE) { Text("${s.name}: ${s.ping} ms, ${s.guilds} servidores") }
                if (s.error.isNotEmpty()) Text(s.error, color = MaterialTheme.colorScheme.error)
            }
            item {
                Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!saved) {
                        OutlinedTextField(
                            token, { token = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Token del bot") }, singleLine = true,
                            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = { TextButton({ show = !show }) { Text(if (show) "Ocultar" else "Ver") } }
                        )
                        Button({
                            busy = true; message = ""
                            scope.launch {
                                runCatching { verifyToken(token) }
                                    .onSuccess { store.token = token; token = ""; saved = true; message = "Bot vinculado: $it" }
                                    .onFailure { message = if (it is java.io.IOException) "Sin internet. Revisa tu conexión." else it.message.orEmpty() }
                                busy = false
                            }
                        }, Modifier.fillMaxWidth(), enabled = token.isNotEmpty() && !busy) { Text(if (busy) "Comprobando…" else "Vincular bot") }
                    } else {
                        val running = s.status != Status.STOPPED
                        Button({
                            if (running) BotService.stop(this@MainActivity)
                            else { store.wanted = true; BotService.start(this@MainActivity) }
                        }, Modifier.fillMaxWidth().height(60.dp)) { Text(if (running) "Detener bot" else "Encender bot", fontSize = 18.sp) }
                        TextButton({ BotService.stop(this@MainActivity); store.token = ""; saved = false; message = "" }) { Text("Cambiar token") }
                    }
                    if (message.isNotEmpty()) Text(message)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Iniciar con el teléfono", Modifier.weight(1f))
                        Switch(boot, { boot = it; store.boot = it })
                    }
                    OutlinedButton({
                        runCatching {
                            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                        }
                    }, Modifier.fillMaxWidth()) { Text("Quitar límite de batería") }
                    Text("Xiaomi, Huawei u Oppo: activa también «Inicio automático». Samsung: pon la app en «Sin restricciones».", fontSize = 13.sp)
                }
            }
            items(logs.asReversed()) { Text(it, Modifier.fillMaxWidth(), fontSize = 12.sp) }
        }
    }

    /** Faro: las ondas solo se mueven cuando hay actividad. */
    @Composable
    private fun Beacon(status: Status) {
        val color by animateColorAsState(
            when (status) { Status.ONLINE -> Color(0xFF3DDC97); Status.CONNECTING -> Color(0xFFFFC247); Status.STOPPED -> Color(0xFF8B8FA8) },
            tween(600), label = "color"
        )
        val wave by rememberInfiniteTransition(label = "ondas").animateFloat(
            0f, 1f, infiniteRepeatable(tween(if (status == Status.ONLINE) 2400 else 900, easing = LinearEasing)), label = "onda"
        )
        val core by animateFloatAsState(if (status == Status.STOPPED) 0.22f else 0.3f, spring(Spring.DampingRatioHighBouncy), label = "núcleo")
        Canvas(Modifier.size(240.dp)) {
            val r = size.minDimension / 2
            if (status != Status.STOPPED) repeat(3) {
                val t = (wave + it / 3f) % 1f
                drawCircle(color.copy(alpha = 1f - t), r * (0.3f + 0.68f * t), style = Stroke(3.dp.toPx()))
            }
            drawCircle(color.copy(alpha = 0.25f), r * (core + 0.08f))
            drawCircle(color, r * core)
        }
    }
}
