package com.botcentinela

import kotlinx.coroutines.*
import okhttp3.*
import org.json.JSONObject

/** Gateway v10. Todo el estado se modifica en un único hilo lógico. */
class Gateway(private val token: String, private val onFatal: () -> Unit) {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val client = OkHttpClient()
    private var socket: WebSocket? = null
    private var heartbeat: Job? = null
    private var retry: Job? = null
    private var session: String? = null
    private var resumeUrl: String? = null
    private var seq: Int? = null
    private var attempt = 0
    private var acked = true
    private var sentAt = 0L

    fun start() { scope.launch { open() } }
    fun reconnect() { scope.launch { attempt = 0; drop("Reconexión solicitada") } }
    fun stop() { socket?.close(1000, null); scope.cancel() }

    private fun open() {
        Bot.state.value = Bot.state.value.copy(status = Status.CONNECTING)
        val base = if (session != null) resumeUrl!! else "wss://gateway.discord.gg"
        socket = client.newWebSocket(Request.Builder().url("$base/?v=10&encoding=json").build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                scope.launch { if (webSocket === socket) handle(JSONObject(text)) }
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
                4014 -> "Activa los intents privilegiados en el Developer Portal"
                else -> "Discord cerró la conexión ($code)"
            }
            Bot.log("ERROR", why)
            socket?.cancel(); socket = null; heartbeat?.cancel()
            Bot.state.value = BotState(error = why)
            onFatal()
        } else {
            if (code == 4007 || code == 4009) session = null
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
                    .put("properties", JSONObject().put("os", "android").put("browser", "centinela").put("device", "centinela")))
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
                session = d!!.getString("session_id")
                resumeUrl = d.getString("resume_gateway_url")
                online(s.copy(name = d.getJSONObject("user").getString("username"), guilds = d.getJSONArray("guilds").length()))
            }
            "RESUMED" -> online(s)
            "GUILD_DELETE" -> if (d?.optBoolean("unavailable") == false) Bot.state.value = s.copy(guilds = maxOf(0, s.guilds - 1))
        }
    }

    private fun online(s: BotState) {
        attempt = 0
        Bot.state.value = s.copy(status = Status.ONLINE, error = "", since = if (s.since == 0L) System.currentTimeMillis() else s.since)
        Bot.log("GATEWAY", "Conectado como ${s.name}")
    }
}
