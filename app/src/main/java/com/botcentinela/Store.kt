package com.botcentinela

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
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
    var botId: String
        get() = prefs.getString("bot_id", "") ?: ""
        set(v) { prefs.edit().putString("bot_id", v).apply() }
    var botName: String
        get() = prefs.getString("bot_name", "") ?: ""
        set(v) { prefs.edit().putString("bot_name", v).apply() }
    var announcementChannelId: String
        get() = prefs.getString("announcement_channel", "") ?: ""
        set(v) { prefs.edit().putString("announcement_channel", v).apply() }
    var wanted: Boolean
        get() = prefs.getBoolean("wanted", false)
        set(v) { prefs.edit().putBoolean("wanted", v).apply() }
    var boot: Boolean
        get() = prefs.getBoolean("boot", false)
        set(v) { prefs.edit().putBoolean("boot", v).apply() }
}

enum class Status(val label: String) { STOPPED("Detenido"), CONNECTING("Conectando"), ONLINE("Conectado") }

data class BotState(
    val status: Status = Status.STOPPED, val name: String = "", val botId: String = "",
    val ping: Long = 0, val guilds: Int = 0, val since: Long = 0, val error: String = ""
)

object Bot {
    val state = MutableStateFlow(BotState())
    val logs = MutableStateFlow(listOf<String>())
    private val secret = Regex("[\\w-]{23,}\\.[\\w-]{6,}\\.[\\w-]{27,}")
    fun log(tag: String, message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        logs.update { (it + "$time  $tag  ${message.replace(secret, "[TOKEN OCULTO]")}").takeLast(500) }
    }
}
