package com.botcentinela

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import kotlinx.coroutines.*
import java.util.concurrent.TimeUnit

class BotService : Service() {
    private var gateway: Gateway? = null
    private var lock: PowerManager.WakeLock? = null
    private var network: Network? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) {
            if (network != null && network != n) gateway?.reconnect()
            network = n
        }
        override fun onLost(n: Network) { Bot.log("WARN", "Red perdida") }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("bot", "Estado del bot", NotificationManager.IMPORTANCE_LOW))
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(callback)
        scope.launch {
            Bot.state.collect {
                if (gateway != null) getSystemService(NotificationManager::class.java).notify(1, notification(it))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, notification(Bot.state.value), type)
        val store = Store(this)
        if (intent?.action == "STOP") { store.wanted = false; stopSelf(); return START_NOT_STICKY }
        if (!store.wanted || store.token.isEmpty()) { stopSelf(); return START_NOT_STICKY }
        if (gateway == null) {
            lock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "centinela:bot").apply { acquire() }
            gateway = Gateway(store.token) { store.wanted = false; stopSelf() }.also { it.start() }
        } else if (intent?.action == "RECONNECT") gateway?.reconnect()
        return START_STICKY
    }

    private fun action(name: String) = PendingIntent.getService(
        this, name.hashCode(), Intent(this, BotService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE
    )

    private fun notification(s: BotState): Notification = NotificationCompat.Builder(this, "bot")
        .setSmallIcon(android.R.drawable.stat_notify_chat)
        .setContentTitle("${s.name.ifEmpty { "Tu bot" }}: ${s.status.label}")
        .setContentText("Ping ${s.ping} ms, ${s.guilds} servidores")
        .setOngoing(true).setOnlyAlertOnce(true)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .addAction(0, "Reconectar", action("RECONNECT"))
        .addAction(0, "Detener", action("STOP"))
        .build()

    override fun onDestroy() {
        scope.cancel()
        gateway?.stop(); gateway = null
        lock?.let { if (it.isHeld) it.release() }
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(callback)
        Bot.state.value = BotState(error = Bot.state.value.error)
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, BotService::class.java)) }
                .onFailure { Bot.log("ERROR", "Android bloqueó el arranque: excluye la app del ahorro de batería") }
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "watchdog", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<Watchdog>(15, TimeUnit.MINUTES).build()
            )
        }
        fun stop(context: Context) {
            Store(context).wanted = false
            WorkManager.getInstance(context).cancelUniqueWork("watchdog")
            context.stopService(Intent(context, BotService::class.java))
        }
    }
}

class Watchdog(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        if (Store(applicationContext).wanted) BotService.start(applicationContext)
        return Result.success()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val store = Store(context)
        if (store.boot && store.wanted) BotService.start(context)
    }
}
