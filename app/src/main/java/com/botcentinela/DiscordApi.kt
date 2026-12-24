package com.botcentinela

import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val DISCORD_API = "https://discord.com/api/v10"
private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
const val BOT_INVITE_PERMISSIONS = "85008"

data class BotIdentity(val id: String, val username: String)
data class CreatedTicket(val id: String, val name: String)

object DiscordApi {
    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()

    fun inviteUrl(botId: String): String =
        "https://discord.com/oauth2/authorize?client_id=$botId&scope=bot%20applications.commands&permissions=$BOT_INVITE_PERMISSIONS"

    suspend fun verifyToken(token: String): BotIdentity = withContext(Dispatchers.IO) {
        val json = request("GET", "/users/@me", token)
        BotIdentity(json.getString("id"), json.getString("username"))
    }

    suspend fun registerCommands(token: String, botId: String): Int = withContext(Dispatchers.IO) {
        val commands = JSONArray()
            .put(command("ping", "Comprueba si AuraCine Bot responde"))
            .put(command("estado", "Muestra el estado del bot"))
            .put(command("uptime", "Muestra cuánto tiempo lleva conectado"))
            .put(command("ayuda", "Muestra los comandos disponibles"))
            .put(command("servidor", "Muestra el ID del servidor actual"))
            .put(command("invitar", "Obtén el enlace para invitar al bot"))
            .put(command("ticket", "Abre un canal privado de soporte"))
            .put(command("cerrar-ticket", "Cierra el canal de soporte actual"))
            .put(command("anunciar", "Publica un anuncio en este canal", true).put("options",
                JSONArray().put(JSONObject().put("type", 3).put("name", "mensaje")
                    .put("description", "Texto del anuncio").put("required", true).put("max_length", 1800))))
        val result = request("PUT", "/applications/$botId/commands", token, commands)
        result.optJSONArray("items")?.length() ?: 0
    }

    suspend fun sendMessage(token: String, channelId: String, message: String) = withContext(Dispatchers.IO) {
        require(channelId.matches(Regex("\\d{15,22}"))) { "El ID del canal no parece válido." }
        require(message.isNotBlank()) { "Escribe un mensaje antes de publicarlo." }
        require(message.length <= 1900) { "El mensaje es demasiado largo (máximo 1900 caracteres)." }
        request("POST", "/channels/$channelId/messages", token,
            JSONObject().put("content", message).put("allowed_mentions", JSONObject().put("parse", JSONArray())))
    }

    suspend fun createTicket(token: String, guildId: String, userId: String, username: String, botId: String): CreatedTicket = withContext(Dispatchers.IO) {
        val safeName = username.lowercase().replace(Regex("[^a-z0-9-]"), "-")
            .replace(Regex("-+"), "-").trim('-').take(35).ifBlank { "miembro" }
        val privateAccess = "68608"
        val overwrites = JSONArray()
            .put(JSONObject().put("id", guildId).put("type", 0).put("deny", "1024").put("allow", "0"))
            .put(JSONObject().put("id", userId).put("type", 1).put("allow", privateAccess).put("deny", "0"))
            .put(JSONObject().put("id", botId).put("type", 1).put("allow", privateAccess).put("deny", "0"))
        val result = request("POST", "/guilds/$guildId/channels", token,
            JSONObject().put("name", "ticket-$safeName").put("type", 0)
                .put("topic", "AuraCine ticket owner:$userId")
                .put("permission_overwrites", overwrites))
        val ticket = CreatedTicket(result.getString("id"), result.getString("name"))
        runCatching {
            request("POST", "/channels/${ticket.id}/messages", token,
                JSONObject().put("content", "Ticket abierto para <@$userId>. Explica aquí cómo podemos ayudarte.")
                    .put("allowed_mentions", JSONObject().put("parse", JSONArray())))
        }
        ticket
    }

    suspend fun closeTicket(token: String, channelId: String, userId: String, canManage: Boolean) = withContext(Dispatchers.IO) {
        require(channelId.matches(Regex("\\d{15,22}"))) { "No se pudo identificar este canal." }
        val channel = request("GET", "/channels/$channelId", token)
        require(channel.optString("name").startsWith("ticket-")) { "Solo funciona dentro de un canal ticket-..." }
        val owner = channel.optString("topic").substringAfter("ticket owner:", "")
        require(canManage || (owner.isNotBlank() && owner == userId)) { "Solo quien abrió el ticket o un moderador puede cerrarlo." }
        request("DELETE", "/channels/$channelId", token)
    }

    suspend fun deferInteraction(interactionId: String, interactionToken: String) = withContext(Dispatchers.IO) {
        val body = JSONObject().put("type", 5).put("data", JSONObject().put("flags", 64))
        request("POST", "/interactions/$interactionId/$interactionToken/callback", null, body)
    }

    suspend fun interactionReply(interactionId: String, interactionToken: String, content: String) = withContext(Dispatchers.IO) {
        val body = JSONObject().put("type", 4).put("data",
            JSONObject().put("content", content.take(1900)).put("flags", 64)
                .put("allowed_mentions", JSONObject().put("parse", JSONArray())))
        request("POST", "/interactions/$interactionId/$interactionToken/callback", null, body)
    }

    suspend fun interactionFollowup(botId: String, interactionToken: String, content: String) = withContext(Dispatchers.IO) {
        val body = JSONObject().put("content", content.take(1900))
            .put("allowed_mentions", JSONObject().put("parse", JSONArray()))
        request("POST", "/webhooks/$botId/$interactionToken", null, body)
    }

    private fun command(name: String, description: String, requireManageGuild: Boolean = false): JSONObject {
        val result = JSONObject().put("name", name).put("description", description).put("type", 1)
        if (requireManageGuild) result.put("default_member_permissions", "32")
        return result
    }

    private fun request(method: String, path: String, token: String?, body: Any? = null): JSONObject {
        val requestBody = body?.toString()?.toRequestBody(JSON_MEDIA)
        val builder = Request.Builder().url(DISCORD_API + path)
            .header("User-Agent", "DiscordBot (https://github.com/yornnielmartinez/symmetrical-octo-potato, 0.2)")
        if (token != null) builder.header("Authorization", "Bot $token")
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post(requestBody ?: "{}".toRequestBody(JSON_MEDIA))
            "PUT" -> builder.put(requestBody ?: "{}".toRequestBody(JSON_MEDIA))
            "PATCH" -> builder.patch(requestBody ?: "{}".toRequestBody(JSON_MEDIA))
            "DELETE" -> builder.delete(requestBody)
            else -> error("Método HTTP no admitido")
        }
        return client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching { JSONObject(text).optString("message") }.getOrDefault("")
                val reason = when (response.code) {
                    401 -> "Token inválido o sesión caducada."
                    403 -> "Discord denegó la acción. Revisa los permisos del bot en el servidor."
                    404 -> "Discord no encontró el canal, servidor o aplicación solicitada."
                    429 -> "Discord limitó temporalmente las solicitudes. Inténtalo de nuevo."
                    else -> "Discord respondió HTTP ${response.code}."
                }
                throw IOException(if (detail.isBlank()) reason else "$reason $detail")
            }
            if (text.isBlank()) JSONObject()
            else if (text.trimStart().startsWith("[")) JSONObject().put("items", JSONArray(text))
            else JSONObject(text)
        }
    }
}

/** Processes application commands delivered as INTERACTION_CREATE Gateway events. */
class DiscordCommandHandler(private val token: String) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun register(botId: String) {
        scope.launch {
            runCatching { DiscordApi.registerCommands(token, botId) }
                .onSuccess { Bot.log("COMANDOS", "$it comandos slash registrados") }
                .onFailure { Bot.log("ERROR", "No se pudieron registrar comandos: ${it.message}") }
        }
    }

    fun handle(interaction: JSONObject, botId: String) {
        scope.launch {
            val interactionId = interaction.optString("id")
            val interactionToken = interaction.optString("token")
            val data = interaction.optJSONObject("data")
            val commandName = data?.optString("name").orEmpty()
            val guildId = interaction.optString("guild_id")
            val channelId = interaction.optString("channel_id")
            val member = interaction.optJSONObject("member")
            val user = member?.optJSONObject("user") ?: interaction.optJSONObject("user")
            val userId = user?.optString("id").orEmpty()
            val username = user?.optString("username") ?: "miembro"
            var deferred = false
            try {
                DiscordApi.deferInteraction(interactionId, interactionToken)
                deferred = true
                val reply = when (commandName) {
                    "ping" -> "🏓 Pong. Latencia de Gateway: ${Bot.state.value.ping} ms."
                    "estado" -> "**AuraCine Bot**\nEstado: ${Bot.state.value.status.label}\nServidores: ${Bot.state.value.guilds}\nLatencia: ${Bot.state.value.ping} ms."
                    "uptime" -> {
                        val started = Bot.state.value.since
                        if (started <= 0L) "El bot todavía no tiene una sesión activa." else {
                            val seconds = ((System.currentTimeMillis() - started).coerceAtLeast(0L) / 1000)
                            val days = seconds / 86400; val hours = (seconds % 86400) / 3600
                            val minutes = (seconds % 3600) / 60; val remainder = seconds % 60
                            "⏱️ Tiempo conectado: ${days}d ${hours}h ${minutes}m ${remainder}s."
                        }
                    }
                    "ayuda" -> "**Comandos de AuraCine Bot**\n/ping latencia · /estado estado y servidores · /uptime tiempo activo · /servidor ID · /invitar enlace · /ticket soporte privado · /cerrar-ticket cerrar ticket · /anunciar publicar (requiere Administrar servidor)."
                    "servidor" -> if (guildId.isBlank()) "Usa este comando dentro de un servidor." else "ID del servidor: $guildId"
                    "invitar" -> "Invita a AuraCine Bot: ${DiscordApi.inviteUrl(botId)}"
                    "ticket" -> if (guildId.isBlank() || userId.isBlank()) "Abre este comando dentro de un servidor." else {
                        val ticket = DiscordApi.createTicket(token, guildId, userId, username, botId)
                        "✅ Ticket creado: <#${ticket.id}>"
                    }
                    "cerrar-ticket" -> {
                        val permissions = member?.optString("permissions")?.toBigIntegerOrNull() ?: java.math.BigInteger.ZERO
                        val moderator = permissions.testBit(4) || permissions.testBit(5)
                        if (channelId.isBlank()) "No se pudo detectar el canal." else {
                            DiscordApi.closeTicket(token, channelId, userId, moderator)
                            "✅ Ticket cerrado."
                        }
                    }
                    "anunciar" -> {
                        val permissions = member?.optString("permissions")?.toBigIntegerOrNull() ?: java.math.BigInteger.ZERO
                        if (!permissions.testBit(5)) throw IllegalStateException("Necesitas el permiso Administrar servidor.")
                        val text = data?.optJSONArray("options")?.optJSONObject(0)?.optString("value").orEmpty()
                        DiscordApi.sendMessage(token, channelId, "📢 **Anuncio de AuraCine**\n$text")
                        "✅ Anuncio publicado en este canal."
                    }
                    else -> "No reconozco ese comando. Usa /ayuda."
                }
                if (deferred) DiscordApi.interactionFollowup(botId, interactionToken, reply)
                else DiscordApi.interactionReply(interactionId, interactionToken, reply)
                Bot.log("COMANDO", "/$commandName ejecutado")
            } catch (error: Exception) {
                val errorText = "⚠️ ${error.message ?: "No se pudo completar el comando."}"
                runCatching {
                    if (deferred) DiscordApi.interactionFollowup(botId, interactionToken, errorText)
                    else DiscordApi.interactionReply(interactionId, interactionToken, errorText)
                }
                Bot.log("ERROR", "/$commandName: ${error.message}")
            }
        }
    }

    fun stop() = scope.cancel()
}
