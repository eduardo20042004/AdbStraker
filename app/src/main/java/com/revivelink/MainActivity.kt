package com.revivelink

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.revivelink.data.DeviceMonitor
import com.revivelink.scrcpy.DeviceSessionManager
import com.revivelink.scrcpy.SessionState
import com.revivelink.ui.DefaultQualityPresets
import kotlinx.coroutines.flow.MutableStateFlow
import com.revivelink.ui.ConnectionScreen
import com.revivelink.ui.MirrorScreen
import com.revivelink.ui.StreamQualityPreset
import com.revivelink.ui.theme.AppThemePreset
import com.revivelink.ui.theme.NeuBackground
import com.revivelink.ui.theme.AdbStrakerTheme
import kotlinx.coroutines.launch

data class ConnectionParams(
    val ip: String,
    val port: Int,
    val preset: StreamQualityPreset,
    val turnScreenOff: Boolean = true,
    val isUsb: Boolean = false,
    val isVps: Boolean = false
)

class MainActivity : ComponentActivity() {

    private lateinit var sessionManager: DeviceSessionManager
    private lateinit var deviceMonitor: DeviceMonitor
    private val monitorConnectFlow = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        sessionManager = DeviceSessionManager(this, lifecycleScope)

        val appPrefs = getSharedPreferences("AdbStrakerPrefs", android.content.Context.MODE_PRIVATE)

        // Real-time device monitor + automatic connections (native config, no manual steps)
        deviceMonitor = DeviceMonitor(this, lifecycleScope)
        deviceMonitor.onAutoConnect = { ip, port, name ->
            try {
                val preset = DefaultQualityPresets.getOrElse(appPrefs.getInt("last_preset_index", 0)) {
                    DefaultQualityPresets.first()
                }
                val params = ConnectionParams(
                    ip = ip,
                    port = port,
                    preset = preset,
                    turnScreenOff = appPrefs.getBoolean("last_screen_off", true),
                    isUsb = false
                )
                val managed = sessionManager.getOrCreate(params, fallbackName = name)
                managed.session.autoReconnectEnabled = appPrefs.getBoolean("auto_reconnect", true)
                sessionManager.switchTo(managed.id)
                monitorConnectFlow.value = true
            } catch (t: Throwable) {
                android.util.Log.w("MainActivity", "Auto-connect failed: ${t.message}")
            }
        }

        setContent {
            var selectedTheme by remember {
                mutableStateOf(AppThemePreset.fromId(appPrefs.getString("app_theme_id", null)))
            }

            AdbStrakerTheme(themePreset = selectedTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = NeuBackground
                ) {
                    val connectedDevices by sessionManager.devices.collectAsState()
                    val activeDeviceId by sessionManager.activeDeviceId.collectAsState()
                    var showConnectionScreen by remember { mutableStateOf(true) }
                    var launchViewOnly by remember { mutableStateOf(false) }

                    val activeDevice = remember(connectedDevices, activeDeviceId) {
                        activeDeviceId?.let { id -> connectedDevices.firstOrNull { it.id == id } }
                    }
                    val isMirroring = !showConnectionScreen && activeDevice != null

                    val activeSessionState: SessionState = if (activeDevice != null) {
                        val st by activeDevice.session.state.collectAsState()
                        st
                    } else {
                        SessionState.Idle
                    }

                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                            contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                        ) {}
                        LaunchedEffect(Unit) {
                            if (androidx.core.content.ContextCompat.checkSelfPermission(
                                    this@MainActivity,
                                    android.Manifest.permission.POST_NOTIFICATIONS
                                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    }

                    val monitorConnectEvent by monitorConnectFlow.collectAsState()
                    LaunchedEffect(monitorConnectEvent) {
                        if (monitorConnectEvent) {
                            showConnectionScreen = false
                            monitorConnectFlow.value = false
                        }
                    }
                    LaunchedEffect(Unit) {
                        deviceMonitor.start()
                    }

                    val hasAnyDevice = connectedDevices.isNotEmpty()
                    LaunchedEffect(isMirroring, connectedDevices.size, activeDevice?.id) {
                        setImmersiveMode(false)
                        if (hasAnyDevice) {
                            try {
                                val targetLabel = when {
                                    connectedDevices.size > 1 -> "${connectedDevices.size} dispositivos conectados"
                                    activeDevice?.params?.isUsb == true -> "Dispositivo USB OTG"
                                    activeDevice?.params?.isVps == true -> "Via VPS (InstaBox)"
                                    activeDevice != null -> "${activeDevice.params.ip}:${activeDevice.params.port}"
                                    else -> "Conectado"
                                }
                                com.revivelink.service.MirroringService.start(
                                    this@MainActivity,
                                    targetLabel
                                )
                            } catch (t: Throwable) {
                                android.util.Log.w("MainActivity", "MirroringService start fallback: ${t.message}")
                            }
                        } else {
                            try {
                                com.revivelink.service.MirroringService.stop(this@MainActivity)
                            } catch (_: Throwable) {}
                        }
                    }

                    LaunchedEffect(activeSessionState, activeDevice?.id) {
                        val st = activeSessionState
                        val dev = activeDevice
                        if (st is SessionState.Connected && dev != null && st.deviceName.isNotBlank()) {
                            sessionManager.updateDeviceName(dev.id, st.deviceName.trim())
                            if (!dev.params.isUsb) {
                                val prefs = getSharedPreferences("AdbStrakerPrefs", android.content.Context.MODE_PRIVATE)
                                val raw = prefs.getString("device_names_by_ip", "{}") ?: "{}"
                                val obj = try { org.json.JSONObject(raw) } catch (_: Throwable) { org.json.JSONObject() }
                                obj.put(dev.params.ip.trim(), st.deviceName.trim())
                                prefs.edit().putString("device_names_by_ip", obj.toString()).apply()
                            }
                        }
                    }

                    var lastHomeBackTime by remember { mutableStateOf(0L) }

                    if (!isMirroring || activeDevice == null) {
                        BackHandler {
                            if (activeDevice != null && showConnectionScreen) {
                                showConnectionScreen = false
                            } else {
                                val now = System.currentTimeMillis()
                                if (now - lastHomeBackTime < 2000L) {
                                    finish()
                                } else {
                                    lastHomeBackTime = now
                                    Toast.makeText(this@MainActivity, "Pressione voltar novamente para sair", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }

                        ConnectionScreen(
                            sessionState = activeSessionState,
                            usbAdbManager = sessionManager.usbAdbManager,
                            deviceMonitor = deviceMonitor,
                            selectedTheme = selectedTheme,
                            onThemeChange = { nextTheme ->
                                selectedTheme = nextTheme
                                appPrefs.edit().putString("app_theme_id", nextTheme.id).apply()
                            },
                            connectedDevices = connectedDevices,
                            onResumeDevice = { deviceId, viewOnly ->
                                launchViewOnly = viewOnly
                                sessionManager.switchTo(deviceId)
                                showConnectionScreen = false
                            },
                            onDisconnectDevice = { deviceId ->
                                val dev = connectedDevices.firstOrNull { it.id == deviceId }
                                val autoWifi = appPrefs.getBoolean("auto_wireless_on_usb_disconnect", false)
                                if (dev != null && dev.params.isUsb && autoWifi && dev.session.adbManager.isConnected) {
                                    lifecycleScope.launch {
                                        val res = dev.session.configureWirelessAndDisconnect(5555)
                                        sessionManager.disconnectDevice(deviceId)
                                        res.onSuccess { ip ->
                                            val label = if (ip.isNotBlank()) "$ip:5555" else "porta 5555"
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Wi-Fi ADB configurado ($label) até o próximo reinício.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Falha ao ativar Wi-Fi ADB: ${err.message}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                } else {
                                    sessionManager.disconnectDevice(deviceId)
                                }
                            },
                            onConnect = { ip, port, preset, turnScreenOff, isUsb, viewOnly, isVps, displayName ->
                                launchViewOnly = viewOnly
                                val params = ConnectionParams(ip, port, preset, turnScreenOff, isUsb, isVps)
                                val raw = appPrefs.getString("device_names_by_ip", "{}") ?: "{}"
                                val knownName = when {
                                    isVps -> displayName
                                    !isUsb -> try { org.json.JSONObject(raw).optString(ip.trim(), "") } catch (_: Throwable) { "" }
                                    else -> "Dispositivo USB"
                                }
                                val managed = sessionManager.getOrCreate(params, fallbackName = knownName)
                                managed.session.autoReconnectEnabled = appPrefs.getBoolean("auto_reconnect", true)
                                managed.session.onWifiIpDetected = { detectedIp ->
                                    val savedSet = appPrefs.getStringSet("saved_ips", emptySet())?.toMutableSet() ?: mutableSetOf()
                                    savedSet.add(detectedIp)
                                    appPrefs.edit()
                                        .putString("last_used_ip", detectedIp)
                                        .putString("last_used_port", "5555")
                                        .putStringSet("saved_ips", savedSet)
                                        .apply()
                                }
                                sessionManager.switchTo(managed.id)
                                showConnectionScreen = false
                            }
                        )
                    } else {
                        BackHandler {
                            activeDevice.session.notifySurfaceDestroyed()
                            showConnectionScreen = true
                        }

                        val handleDisconnectDevice: (String) -> Unit = { targetId ->
                            val dev = connectedDevices.firstOrNull { it.id == targetId }
                            val autoWifi = appPrefs.getBoolean("auto_wireless_on_usb_disconnect", false)
                            if (dev != null && dev.params.isUsb && autoWifi && dev.session.adbManager.isConnected) {
                                lifecycleScope.launch {
                                    val res = dev.session.configureWirelessAndDisconnect(5555)
                                    sessionManager.disconnectDevice(targetId)
                                    if (sessionManager.activeDeviceId.value == null) {
                                        showConnectionScreen = true
                                    }
                                    res.onSuccess { ip ->
                                        val label = if (ip.isNotBlank()) "$ip:5555" else "porta 5555"
                                        Toast.makeText(
                                            this@MainActivity,
                                            "Wi-Fi ADB configurado ($label) até o próximo reinício.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            } else {
                                sessionManager.disconnectDevice(targetId)
                                if (sessionManager.activeDeviceId.value == null) {
                                    showConnectionScreen = true
                                }
                            }
                        }

                        MirrorScreen(
                            deviceId = activeDevice.id,
                            session = activeDevice.session,
                            targetIp = activeDevice.params.ip,
                            targetPort = activeDevice.params.port,
                            preset = activeDevice.params.preset,
                            initialScreenOff = activeDevice.params.turnScreenOff,
                            isUsb = activeDevice.params.isUsb,
                            initialViewOnly = launchViewOnly,
                            isVps = activeDevice.params.isVps,
                            onFullscreenChange = { immersive ->
                                setImmersiveMode(immersive)
                            },
                            connectedDevices = connectedDevices,
                            onSwitchDevice = { targetId ->
                                sessionManager.switchTo(targetId)
                            },
                            onAddDevice = {
                                activeDevice.session.notifySurfaceDestroyed()
                                showConnectionScreen = true
                            },
                            onDisconnect = { handleDisconnectDevice(activeDevice.id) },
                            onDisconnectDevice = handleDisconnectDevice
                        )
                    }
                }
            }
        }
    }

    private fun setImmersiveMode(immersive: Boolean) {
        try {
            val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
            if (immersive) {
                windowInsetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                windowInsetsController.show(WindowInsetsCompat.Type.systemBars())
            }
        } catch (_: Throwable) {}
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            com.revivelink.service.MirroringService.stop(this)
        } catch (_: Throwable) {}
        sessionManager.disconnectAll()
    }
}
