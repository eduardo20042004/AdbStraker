package com.revivelink.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket

/** Live reachability of one saved target device. */
data class DeviceLiveStatus(
    val ip: String,
    val port: Int,
    val name: String,
    val online: Boolean,
    val lastChangeMs: Long,
    val lastCheckMs: Long,
    val neverSeen: Boolean = false
)

/** Pure transition logic so unit tests can cover auto-connect decisions. */
object MonitorLogic {

    const val EVENT_NONE = 0
    const val EVENT_CAME_ONLINE = 1
    const val EVENT_WENT_OFFLINE = 2

    /** Compares previous and current reachability and returns an EVENT_* constant. */
    fun evaluate(previous: DeviceLiveStatus?, current: DeviceLiveStatus): Int {
        if (previous == null || previous.neverSeen) {
            return EVENT_NONE
        }
        return when {
            !previous.online && current.online -> EVENT_CAME_ONLINE
            previous.online && !current.online -> EVENT_WENT_OFFLINE
            else -> EVENT_NONE
        }
    }
}

/**
 * Real-time monitor for saved target devices ("sem suspensão" while the app is
 * open): probes each saved IP:port over TCP every [intervalSeconds] seconds,
 * publishes live online/offline status, and can trigger automatic connections:
 * - when a device transitions offline -> online (if [autoConnectOnline] pref);
 * - once at startup, when the last used device is reachable.
 */
class DeviceMonitor(
    private val context: Context,
    private val coroutineScope: CoroutineScope
) {
    companion object {
        private const val TAG = "DeviceMonitor"
        private const val PREFS = "AdbStrakerPrefs"
        private const val TCP_TIMEOUT_MS = 1800
        fun defaultIntervalSeconds() = 30
    }

    private val _status = MutableStateFlow<Map<String, DeviceLiveStatus>>(emptyMap())
    val status: StateFlow<Map<String, DeviceLiveStatus>> = _status.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _lastAutoConnect = MutableStateFlow<String?>(null)
    val lastAutoConnect: StateFlow<String?> = _lastAutoConnect.asStateFlow()

    private var monitorJob: Job? = null
    private var startupCheckDone = false

    /** Set by MainActivity to trigger an actual connection (ip, port, name). */
    var onAutoConnect: ((ip: String, port: Int, name: String) -> Unit)? = null

    private fun prefs() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun savedTargets(): List<Triple<String, Int, String>> {
        val p = prefs()
        val ips = p.getStringSet("saved_ips", emptySet())?.toList() ?: emptyList()
        val ports = parsePortsJson(p.getString("device_ports_by_ip", "{}") ?: "{}")
        val names = parseNamesJson(p.getString("device_names_by_ip", "{}") ?: "{}")
        val lastPort = p.getString("last_used_port", "5555")?.toIntOrNull() ?: 5555
        return ips.map { ip ->
            Triple(ip, ports[ip] ?: lastPort, names[ip] ?: ip)
        }.sortedByDescending { it.first == (p.getString("last_used_ip", "") ?: "") }
    }

    private fun parsePortsJson(raw: String): Map<String, Int> {
        return try {
            val obj = JSONObject(raw)
            buildMap { obj.keys().forEach { k -> put(k, obj.optInt(k, 5555)) } }
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private fun parseNamesJson(raw: String): Map<String, String> {
        return try {
            val obj = JSONObject(raw)
            buildMap { obj.keys().forEach { k -> put(k, obj.optString(k, k)) } }
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    fun isMonitorEnabled(): Boolean = prefs().getBoolean("monitor_enabled", true)
    fun isAutoConnectOnline(): Boolean = prefs().getBoolean("auto_connect_online", true)

    fun setMonitorEnabled(enabled: Boolean) {
        prefs().edit().putBoolean("monitor_enabled", enabled).apply()
        if (enabled) start() else stop()
    }

    fun setAutoConnectOnline(enabled: Boolean) {
        prefs().edit().putBoolean("auto_connect_online", enabled).apply()
    }

    fun start() {
        if (monitorJob?.isActive == true) return
        if (!isMonitorEnabled()) return
        startupCheckDone = false
        _isRunning.value = true
        monitorJob = coroutineScope.launch(Dispatchers.IO) {
            AppLogBuffer.add(TAG, "Monitor de dispositivos iniciado (varredura a cada ${defaultIntervalSeconds()}s)")
            while (isActive && isMonitorEnabled()) {
                runProbeCycle()
                delay(defaultIntervalSeconds() * 1000L)
            }
            _isRunning.value = false
        }
    }

    fun stop() {
        monitorJob?.cancel()
        monitorJob = null
        _isRunning.value = false
    }

    /** One probe pass over all saved targets; returns newly online targets. */
    suspend fun runProbeCycle(forceStartupConnect: Boolean = false): List<DeviceLiveStatus> {
        val targets = savedTargets()
        if (targets.isEmpty()) return emptyList()
        val previous = _status.value
        val now = System.currentTimeMillis()
        val cameOnline = mutableListOf<DeviceLiveStatus>()
        val next = mutableMapOf<String, DeviceLiveStatus>()

        for ((ip, port, name) in targets) {
            val key = "$ip:$port"
            val online = probeTcp(ip, port)
            val prev = previous[key]
            val entry = DeviceLiveStatus(
                ip = ip,
                port = port,
                name = name,
                online = online,
                lastChangeMs = if (prev != null && prev.online != online) now else (prev?.lastChangeMs ?: now),
                lastCheckMs = now
            )
            next[key] = entry
            if (MonitorLogic.evaluate(prev, entry) == MonitorLogic.EVENT_CAME_ONLINE) {
                cameOnline.add(entry)
            }
        }

        _status.value = next

        // Startup auto-connect: last used device reachable and nothing connected yet.
        if (!startupCheckDone) {
            startupCheckDone = true
            val lastUsed = targets.firstOrNull()
            if (forceStartupConnect || lastUsed != null) {
                val status = lastUsed?.let { next["${it.first}:${it.second}"] }
                if (status?.online == true && onAutoConnect != null && isAutoConnectOnline()) {
                    AppLogBuffer.add(TAG, "Auto-conexão inicial: ${status.name} (${status.ip}:${status.port})")
                    _lastAutoConnect.value = "${status.ip}:${status.port}"
                    onAutoConnect?.invoke(status.ip, status.port, status.name)
                }
            }
        }

        // Devices that just came back online are reconnected automatically.
        if (isAutoConnectOnline() && onAutoConnect != null) {
            for (dev in cameOnline) {
                AppLogBuffer.add(TAG, "${dev.name} voltou a ficar online — reconectando automaticamente")
                _lastAutoConnect.value = "${dev.ip}:${dev.port}"
                onAutoConnect?.invoke(dev.ip, dev.port, dev.name)
            }
        }
        return cameOnline
    }

    private suspend fun probeTcp(ip: String, port: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), TCP_TIMEOUT_MS)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }
}
