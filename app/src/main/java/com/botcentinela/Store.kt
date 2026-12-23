package com.botcentinela

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Store(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context, "secure",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
    var token: String
        get() = prefs.getString("token", "") ?: ""
        set(v) { prefs.edit().putString("token", v).apply() }
    var wanted: Boolean
        get() = prefs.getBoolean("wanted", false)
        set(v) { prefs.edit().putBoolean("wanted", v).apply() }
    var boot: Boolean
        get() = prefs.getBoolean("boot", false)
        set(v) { prefs.edit().putBoolean("boot", v).apply() }
}

enum class Status(val label: String) { STOPPED("Detenido"), CONNECTING("Reconectando"), ONLINE("Conectado") }

data class BotState(
    val status: Status = Status.STOPPED, val name: String = "", val ping: Long = 0,
    val guilds: Int = 0, val since: Long = 0, val error: String = ""
)

object Bot {
    val state = MutableStateFlow(BotState())
    val logs = MutableStateFlow(listOf<String>())
    private val secret = Regex("[\\w-]{23,}\\.[\\w-]{6,}\\.[\\w-]{27,}")
    fun log(tag: String, message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        logs.update { (it + "$time  $tag  ${message.replace(secret, "[TOKEN]")}").takeLast(500) }
    }
}

/** Devuelve el nombre del bot o lanza un error legible. */
suspend fun verifyToken(token: String): String = withContext(Dispatchers.IO) {
    val request = Request.Builder().url("https://discord.com/api/v10/users/@me")
        .header("Authorization", "Bot $token")
        .header("User-Agent", "DiscordBot (https://github.com, 0.1)").build()
    OkHttpClient().newCall(request).execute().use {
        when {
            it.code == 401 -> error("Token inválido. Cópialo de nuevo desde el Developer Portal.")
            it.code == 429 -> error("Demasiados intentos. Espera ${it.header("Retry-After") ?: "unos"} segundos.")
            !it.isSuccessful -> error("Discord respondió ${it.code}. Inténtalo más tarde.")
            else -> JSONObject(it.body!!.string()).getString("username")
        }
    }
}
