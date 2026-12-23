package com.revivelink.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.revivelink.MainActivity
import com.revivelink.R
import com.revivelink.data.AppLogBuffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MirroringService : Service() {

    companion object {
        private const val TAG = "MirroringService"
        private const val CHANNEL_ID = "revivelink_mirroring_channel"
        private const val NOTIFICATION_ID = 4101
        private const val EXTRA_TARGET_ADDRESS = "extra_target_address"
        const val ACTION_STOP_MIRRORING = "com.revivelink.action.STOP_MIRRORING"

        private val _networkAvailable = MutableStateFlow(true)
        val networkAvailable: StateFlow<Boolean> = _networkAvailable.asStateFlow()

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context, targetAddress: String) {
            try {
                val intent = Intent(context, MirroringService::class.java).apply {
                    putExtra(EXTRA_TARGET_ADDRESS, targetAddress)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to launch MirroringService: ${t.message}")
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context, MirroringService::class.java)
                context.stopService(intent)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to stop MirroringService: ${t.message}")
            }
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        _isRunning.value = true
        try {
            createNotificationChannel()
            acquireLocks()
            registerNetworkCallback()
            AppLogBuffer.add(TAG, "Serviço de espelhamento iniciado")
        } catch (t: Throwable) {
            Log.w(TAG, "onCreate init error: ${t.message}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_MIRRORING) {
            AppLogBuffer.add(TAG, "Parada solicitada pela notificação")
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val targetAddress = intent?.getStringExtra(EXTRA_TARGET_ADDRESS) ?: "Dispositivo alvo"
            val notification = buildNotification(targetAddress)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    } else {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST
                    }
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "startForeground error: ${t.message}")
        }

        return START_STICKY
    }

    private fun registerNetworkCallback() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            connectivityManager = cm
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _networkAvailable.value = true
                    AppLogBuffer.add(TAG, "Rede disponível")
                }

                override fun onLost(network: Network) {
                    _networkAvailable.value = false
                    AppLogBuffer.add(TAG, "Conexão de rede perdida", isError = true)
                }
            }
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
        } catch (t: Throwable) {
            Log.w(TAG, "NetworkCallback registration failed: ${t.message}")
        }
    }

    private fun unregisterNetworkCallback() {
        try {
            networkCallback?.let { connectivityManager?.unregisterNetworkCallback(it) }
        } catch (_: Throwable) {}
        networkCallback = null
    }

    private fun acquireLocks() {
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AdbStraker:WakeLock").apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to acquire WakeLock: ${e.message}")
        }

        try {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            wifiLock = wifiManager.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "AdbStraker:WifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to acquire WifiLock: ${e.message}")
        }
    }

    private fun releaseLocks() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Throwable) {}
        wakeLock = null

        try {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Throwable) {}
        wifiLock = null
    }

    private fun createNotificationChannel() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Sessão de Espelhamento Ativa",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Mantém o espelhamento remoto ativo em segundo plano"
                    setShowBadge(false)
                }
                val manager = getSystemService(NotificationManager::class.java)
                manager?.createNotificationChannel(channel)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to create notification channel: ${t.message}")
        }
    }

    private fun buildNotification(targetAddress: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, MirroringService::class.java).apply {
            action = ACTION_STOP_MIRRORING
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val logoBitmap = try {
            BitmapFactory.decodeResource(resources, R.drawable.app_logo)
        } catch (_: Exception) {
            null
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ReviveLink Espelhamento Ativo")
            .setContentText("Conectado a $targetAddress")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .addAction(0, "Parar", stopPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)

        if (logoBitmap != null) {
            builder.setLargeIcon(logoBitmap)
        }

        return builder.build()
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        unregisterNetworkCallback()
        releaseLocks()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Throwable) {}
        AppLogBuffer.add(TAG, "Serviço de espelhamento encerrado")
    }
}
