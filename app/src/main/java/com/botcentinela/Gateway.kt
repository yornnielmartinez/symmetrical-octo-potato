package com.botcentinela

import kotlinx.coroutines.*
import okhttp3.*
import org.json.JSONObject

/** Discord Gateway v10: heartbeat, reconnection, commands and server presence. */
class Gateway(private val token: String, private val onFatal: () -> Unit) {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val client = OkHttpClient()
    private val commands = DiscordCommandHandler(token)
    private var socket: WebSocket? = null
    private var heartbeat: Job? = null
    private var retry: Job? = null
    private var session: String? = null
    private var resumeUrl: String? = null
    private var seq: Int? = null
    private var attempt = 0
    private var acked = true
    private var sentAt = 0L
    private val guildIds = mutableSetOf<String>()

    fun start() { scope.launch { open() } }
    fun reconnect() { scope.launch { attempt = 0; drop("Reconexión solicitada") } }
    fun stop() { commands.stop(); socket?.close(1000, null); scope.cancel() }

    private fun open() {
        Bot.state.value = Bot.state.value.copy(status = Status.CONNECTING)
        val base = if (session != null) resumeUrl!! else "wss://gateway.discord.gg"
        socket = client.newWebSocket(Request.Builder().url("$base/?v=10&encoding=json").build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                scope.launch {
                    if (webSocket === socket) runCatching { handle(JSONObject(text)) }
                        .onFailure { Bot.log("ERROR", "Evento Gateway: ${it.message}") }
                }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                scope.launch { if (webSocket === socket) closed(code) }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                scope.launch { if (webSocket === socket) drop("Sin conexión: ${t.javaClass.simpleName}") }
            }
        })
    }

    private fun closed(code: Int) {
        if (code == 4004 || code in 4010..4014) {
            val why = when (code) {
                4004 -> "Token rechazado"
                4014 -> "Discord rechazó los intents. Revisa Developer Portal."
                else -> "Discord cerró la conexión ($code)"
            }
            Bot.log("ERROR", why)
            socket?.cancel(); socket = null; heartbeat?.cancel()
            Bot.state.value = BotState(error = why)
            onFatal()
        } else {
            if (code == 4007 || code == 4009) { session = null; seq = null }
            drop("Cierre $code")
        }
    }

    private fun drop(why: String) {
        heartbeat?.cancel(); retry?.cancel()
        socket?.cancel(); socket = null
        val wait = minOf(1000L shl minOf(attempt++, 6), 60_000L)
        Bot.log("WARN", "$why. Reintento en ${wait / 1000} s")
        Bot.state.value = Bot.state.value.copy(status = Status.CONNECTING, ping = 0)
        retry = scope.launch { delay(wait); open() }
    }

    private fun send(op: Int, data: Any?) {
        socket?.send(JSONObject().put("op", op).put("d", data ?: JSONObject.NULL).toString())
    }
    private fun beat() { acked = false; sentAt = System.currentTimeMillis(); send(1, seq) }

    private fun handle(p: JSONObject) {
        if (!p.isNull("s")) seq = p.getInt("s")
        when (p.getInt("op")) {
            10 -> {
                val every = p.getJSONObject("d").getLong("heartbeat_interval")
                acked = true
                heartbeat?.cancel()
                heartbeat = scope.launch {
                    delay((every * Math.random()).toLong())
                    while (isActive) {
                        if (!acked) { drop("Discord no respondió al heartbeat"); break }
                        beat(); delay(every)
                    }
                }
                val id = session
                if (id != null) send(6, JSONObject().put("token", token).put("session_id", id).put("seq", seq))
                else send(2, JSONObject().put("token", token).put("intents", 1)
                    .put("properties", JSONObject().put("os", "android").put("browser", "centinela-tv").put("device", "centinela-tv")))
            }
            11 -> { acked = true; Bot.state.value = Bot.state.value.copy(ping = System.currentTimeMillis() - sentAt) }
            1 -> beat()
            7 -> drop("Discord pidió reconectar")
            9 -> { if (!p.optBoolean("d")) { session = null; seq = null }; drop("Sesión no válida") }
            0 -> dispatch(p.getString("t"), p.optJSONObject("d"))
        }
    }

    private fun dispatch(type: String, d: JSONObject?) {
        val s = Bot.state.value
        when (type) {
            "READY" -> {
                val user = d!!.getJSONObject("user")
                val botId = user.getString("id")
                session = d.getString("session_id")
                resumeUrl = d.getString("resume_gateway_url")
                val guilds = d.getJSONArray("guilds")
                guildIds.clear()
                for (index in 0 until guilds.length()) guilds.optJSONObject(index)?.optString("id")?.let { guildIds.add(it) }
                online(s.copy(name = user.getString("username"), botId = botId, guilds = guildIds.size))
                commands.register(botId)
            }
            "RESUMED" -> online(s)
            "GUILD_CREATE" -> d?.optString("id")?.takeIf { it.isNotBlank() }?.let {
                guildIds.add(it); Bot.state.value = s.copy(guilds = guildIds.size)
            }
            "GUILD_DELETE" -> if (d?.optBoolean("unavailable") == false) {
                d.optString("id").let { guildIds.remove(it) }
                Bot.state.value = s.copy(guilds = guildIds.size)
            }
            "INTERACTION_CREATE" -> if (d != null) commands.handle(d, s.botId)
        }
    }

    private fun online(s: BotState) {
        attempt = 0
        Bot.state.value = s.copy(status = Status.ONLINE, error = "", since = if (s.since == 0L) System.currentTimeMillis() else s.since)
        Bot.log("GATEWAY", "Conectado como ${s.name}")
    }
}
