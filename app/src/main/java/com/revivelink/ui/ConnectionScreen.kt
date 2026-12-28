package com.revivelink.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.revivelink.BuildConfig
import com.revivelink.R
import com.revivelink.adb.AdbManager
import com.revivelink.adb.AdbPairingManager
import com.revivelink.data.RecordingRepository
import com.revivelink.discovery.DiscoveredHostDevice
import com.revivelink.discovery.HostDiscoveryManager
import com.revivelink.scrcpy.ManagedDevice
import com.revivelink.scrcpy.SessionState
import com.revivelink.ui.theme.AppThemePreset
import com.revivelink.ui.theme.NeuAccentCoral
import com.revivelink.ui.theme.NeuAccentCoralBorder
import com.revivelink.ui.theme.NeuAccentCoralLight
import com.revivelink.ui.theme.NeuBackground
import com.revivelink.ui.theme.NeuBorderSoft
import com.revivelink.ui.theme.NeuCyanLive
import com.revivelink.ui.theme.NeuDarkShadow
import com.revivelink.ui.theme.NeuDivider
import com.revivelink.ui.theme.NeuSuccess
import com.revivelink.ui.theme.NeuSuccessSoft
import com.revivelink.ui.theme.NeuSurface
import com.revivelink.ui.theme.NeuSurfaceBright
import com.revivelink.ui.theme.NeuSurfaceSunken
import com.revivelink.ui.theme.NeuTextMuted
import com.revivelink.ui.theme.NeuTextPrimary
import com.revivelink.ui.theme.NeuTextSecondary
import com.revivelink.update.AppUpdateManager
import com.revivelink.update.UpdateState
import com.revivelink.usb.UsbAdbManager
import java.util.Locale
import java.util.Date
import java.text.SimpleDateFormat
import com.revivelink.data.DeviceLiveStatus
import com.revivelink.data.DeviceMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.revivelink.vps.DeviceRegistry
import com.revivelink.vps.DeviceRegistryStore
import com.revivelink.vps.InstaBoxClient
import com.revivelink.vps.RelayDevice
import com.revivelink.vps.VpsBridges

private enum class HomeSubScreen {
    NONE,
    DISCOVERY,
    COMPANION,
    RECORDINGS,
    SECURITY,
    SETTINGS
}

@Composable
fun ConnectionScreen(
    sessionState: SessionState,
    usbAdbManager: UsbAdbManager,
    deviceMonitor: DeviceMonitor? = null,
    selectedTheme: AppThemePreset,
    onThemeChange: (AppThemePreset) -> Unit,
    onConnect: (ip: String, port: Int, preset: StreamQualityPreset, turnScreenOff: Boolean, isUsb: Boolean, viewOnly: Boolean, isVps: Boolean, displayName: String) -> Unit,
    modifier: Modifier = Modifier,
    connectedDevices: List<ManagedDevice> = emptyList(),
    onResumeDevice: (String, Boolean) -> Unit = { _, _ -> },
    onDisconnectDevice: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val pairingManager = remember { AdbPairingManager(context) }
    val discoveryManager = remember { HostDiscoveryManager(context) }
    val updateManager = remember { AppUpdateManager(context) }
    val recordingRepository = remember { RecordingRepository(context) }
    val sharedPrefs = remember { context.getSharedPreferences("AdbStrakerPrefs", Context.MODE_PRIVATE) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val updateState by updateManager.state.collectAsState()

    val monitorStatus by remember {
        deviceMonitor?.status ?: kotlinx.coroutines.flow.MutableStateFlow<Map<String, DeviceLiveStatus>>(emptyMap())
    }.collectAsState()
    var monitorOn by remember { mutableStateOf(deviceMonitor?.isMonitorEnabled() ?: false) }
    var autoOnline by remember { mutableStateOf(deviceMonitor?.isAutoConnectOnline() ?: true) }

    var savedIps by remember {
        mutableStateOf(sharedPrefs.getStringSet("saved_ips", emptySet())?.toList() ?: emptyList())
    }
    var deviceNamesByIp by remember {
        val raw = sharedPrefs.getString("device_names_by_ip", "{}") ?: "{}"
        val map = mutableMapOf<String, String>()
        try {
            val obj = org.json.JSONObject(raw)
            obj.keys().forEach { key ->
                val v = obj.optString(key, "")
                if (v.isNotBlank()) map[key] = v
            }
        } catch (_: Throwable) {}
        mutableStateOf(map.toMap())
    }

    var selectedMode by remember { mutableStateOf(ConnectionMode.WIFI) }
    var targetInput by remember {
        val savedIp = sharedPrefs.getString("last_used_ip", "")?.takeIf { it.isNotBlank() } ?: AdbManager.DEFAULT_IP
        val savedPort = sharedPrefs.getString("last_used_port", AdbManager.DEFAULT_PORT.toString()) ?: AdbManager.DEFAULT_PORT.toString()
        mutableStateOf("$savedIp:$savedPort")
    }

    var autoDetectEnabled by remember { mutableStateOf(sharedPrefs.getBoolean("auto_detect_hosts", true)) }
    var autoReconnectEnabled by remember { mutableStateOf(sharedPrefs.getBoolean("auto_reconnect", true)) }
    var autoWirelessOnUsbDisconnect by remember {
        mutableStateOf(sharedPrefs.getBoolean("auto_wireless_on_usb_disconnect", false))
    }
    var turnScreenOffOnConnect by remember { mutableStateOf(sharedPrefs.getBoolean("last_screen_off", true)) }
    var defaultRecordSeconds by remember { mutableIntStateOf(sharedPrefs.getInt("default_record_seconds", 30)) }

    var discoveredHosts by remember { mutableStateOf<List<DiscoveredHostDevice>>(emptyList()) }
    var isScanningHosts by remember { mutableStateOf(false) }

    var discoveredUsbDevice by remember { mutableStateOf<UsbAdbManager.DiscoveredAdbDevice?>(null) }
    var isSwitchingToWireless by remember { mutableStateOf(false) }
    var switchStatusMessage by remember { mutableStateOf<String?>(null) }
    var switchStatusIsError by remember { mutableStateOf(false) }

    var activeSubScreen by remember { mutableStateOf(HomeSubScreen.NONE) }
    var showPairingDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showQuickGuideDialog by remember { mutableStateOf(false) }
    var selectedActionTarget by remember { mutableStateOf<TargetActionInfo?>(null) }
    var actionDialogRecordingBusy by remember { mutableStateOf(false) }
    var actionDialogRecordingMsg by remember { mutableStateOf<String?>(null) }

    val presets = remember { DefaultQualityPresets }
    var selectedPreset by remember {
        val savedIndex = sharedPrefs.getInt("last_preset_index", 0)
        mutableStateOf(presets.getOrElse(savedIndex) { presets[0] })
    }

    fun parseTarget(raw: String): Pair<String, Int> {
        val trimmed = raw.trim()
        val parts = trimmed.split(":")
        val ip = parts.firstOrNull().orEmpty().trim()
        val port = parts.getOrNull(1)?.toIntOrNull() ?: AdbManager.DEFAULT_PORT
        return ip to port
    }

    fun saveKnownTarget(ip: String, port: Int, name: String = "") {
        if (ip.isBlank()) return
        val newSet = savedIps.toMutableSet().apply { add(ip) }
        val newNames = deviceNamesByIp.toMutableMap()
        if (name.isNotBlank()) {
            newNames[ip] = name.trim()
        }
        val json = org.json.JSONObject()
        newNames.forEach { (k, v) -> json.put(k, v) }
        val portsRaw = sharedPrefs.getString("device_ports_by_ip", "{}") ?: "{}"
        val ports = try { org.json.JSONObject(portsRaw) } catch (_: Throwable) { org.json.JSONObject() }
        ports.put(ip, port)
        val portsJson = org.json.JSONObject()
        ports.keys().forEach { key -> portsJson.put(key, ports.optInt(key, 5555)) }
        sharedPrefs.edit()
            .putString("last_used_ip", ip)
            .putString("last_used_port", port.toString())
            .putStringSet("saved_ips", newSet)
            .putString("device_names_by_ip", json.toString())
            .putString("device_ports_by_ip", portsJson.toString())
            .apply()
        savedIps = newSet.toList()
        deviceNamesByIp = newNames.toMap()
    }

    fun runQuickHostScan() {
        if (isScanningHosts) return
        isScanningHosts = true
        coroutineScope.launch {
            val found = discoveryManager.searchHosts(timeoutMs = 1800)
            discoveredHosts = found
            found.forEach { host ->
                saveKnownTarget(host.ip, host.port, host.name)
            }
            isScanningHosts = false
        }
    }

    LaunchedEffect(Unit) {
        updateManager.checkForUpdates(force = false)
        if (autoDetectEnabled) {
            runQuickHostScan()
        }
    }

    LaunchedEffect(selectedMode) {
        if (selectedMode == ConnectionMode.USB) {
            discoveredUsbDevice = usbAdbManager.findConnectedAdbDevice()
        }
    }

    val isConnecting = sessionState is SessionState.Connecting
    val isUsbMode = selectedMode == ConnectionMode.USB
    val isVpsMode = selectedMode == ConnectionMode.VPS
    val hasUpdateBadge = updateState is UpdateState.Available || updateState is UpdateState.ReadyToInstall

    // Handle Drawer Sub-Screens cleanly with BackHandler
    if (activeSubScreen != HomeSubScreen.NONE) {
        BackHandler { activeSubScreen = HomeSubScreen.NONE }
        when (activeSubScreen) {
            HomeSubScreen.DISCOVERY -> DeviceDiscoveryScreen(
                discoveryManager = discoveryManager,
                onDeviceSelected = { selectedIp, selectedPort, selectedName ->
                    targetInput = "$selectedIp:$selectedPort"
                    saveKnownTarget(selectedIp, selectedPort, selectedName)
                    activeSubScreen = HomeSubScreen.NONE
                    onConnect(selectedIp, selectedPort, selectedPreset, turnScreenOffOnConnect, false, false, false, "")
                },
                onBack = { activeSubScreen = HomeSubScreen.NONE }
            )
            HomeSubScreen.COMPANION -> {
                val activeUsbDev = connectedDevices.firstOrNull { it.params.isUsb && it.session.adbManager.isConnected }
                val activeWifiDev = connectedDevices.firstOrNull { !it.params.isUsb && it.session.adbManager.isConnected }
                CompanionDeployScreen(
                    usbAdbManager = usbAdbManager,
                    initialWifiTarget = targetInput,
                    activeUsbAdbManager = activeUsbDev?.session?.adbManager,
                    activeWifiAdbManager = activeWifiDev?.session?.adbManager,
                    onWifiIpDetected = { ip, port ->
                        targetInput = "$ip:$port"
                        saveKnownTarget(ip, port)
                    },
                    onBack = { activeSubScreen = HomeSubScreen.NONE }
                )
            }
            HomeSubScreen.RECORDINGS -> RecordedFilesScreen(
                repository = recordingRepository,
                onBack = { activeSubScreen = HomeSubScreen.NONE }
            )
            HomeSubScreen.SECURITY -> {
                val activeDev = connectedDevices.firstOrNull { it.session.adbManager.isConnected }
                SecurityAuthScreen(
                    pairedCount = savedIps.count { pairingManager.isDevicePaired(it) },
                    activeAdbManager = activeDev?.session?.adbManager,
                    activeDeviceName = activeDev?.lastKnownName,
                    onBack = { activeSubScreen = HomeSubScreen.NONE }
                )
            }
            HomeSubScreen.SETTINGS -> AppSettingsScreen(
                selectedTheme = selectedTheme,
                onThemeChange = onThemeChange,
                defaultMaxSize = selectedPreset.maxSize,
                onDefaultMaxSizeChange = { maxPx ->
                    val matchIndex = presets.indexOfFirst { it.maxSize == maxPx }.takeIf { it >= 0 }
                        ?: presets.indexOfFirst { it.maxSize >= maxPx }.takeIf { it >= 0 }
                        ?: presets.lastIndex
                    selectedPreset = presets[matchIndex]
                    sharedPrefs.edit()
                        .putInt("last_preset_index", matchIndex)
                        .putInt("preferred_cap_px", maxPx)
                        .apply()
                },
                defaultRecordSeconds = defaultRecordSeconds,
                onDefaultRecordSecondsChange = { sec ->
                    defaultRecordSeconds = sec
                    sharedPrefs.edit().putInt("default_record_seconds", sec).apply()
                },
                autoReconnect = autoReconnectEnabled,
                onAutoReconnectChange = { enabled ->
                    autoReconnectEnabled = enabled
                    sharedPrefs.edit().putBoolean("auto_reconnect", enabled).apply()
                    connectedDevices.forEach { it.session.autoReconnectEnabled = enabled }
                },
                defaultScreenOff = turnScreenOffOnConnect,
                onDefaultScreenOffChange = { enabled ->
                    turnScreenOffOnConnect = enabled
                    sharedPrefs.edit().putBoolean("last_screen_off", enabled).apply()
                },
                autoWirelessOnUsbDisconnect = autoWirelessOnUsbDisconnect,
                onAutoWirelessOnUsbDisconnectChange = { enabled ->
                    autoWirelessOnUsbDisconnect = enabled
                    sharedPrefs.edit().putBoolean("auto_wireless_on_usb_disconnect", enabled).apply()
                },
                onBack = { activeSubScreen = HomeSubScreen.NONE }
            )
            HomeSubScreen.NONE -> Unit
        }
        return
    }

    // Back from open drawer closes it; back from USB returns to Wi-Fi
    BackHandler(enabled = drawerState.isOpen) {
        coroutineScope.launch { drawerState.close() }
    }
    BackHandler(enabled = !drawerState.isOpen && selectedMode == ConnectionMode.USB && !showPairingDialog && !showAboutDialog) {
        selectedMode = ConnectionMode.WIFI
    }

    // Build unified device cards list (connected first, then discovered, then saved)
    val devicePortsByIp = remember(savedIps, deviceNamesByIp) {
        val raw = sharedPrefs.getString("device_ports_by_ip", "{}") ?: "{}"
        val map = mutableMapOf<String, Int>()
        try {
            val obj = org.json.JSONObject(raw)
            obj.keys().forEach { key -> map[key] = obj.optInt(key, 5555) }
        } catch (_: Throwable) {}
        map.toMap()
    }
    val deviceItems = remember(connectedDevices, discoveredHosts, savedIps, deviceNamesByIp) {
        val result = mutableListOf<TargetActionInfo>()
        val seenKeys = mutableSetOf<String>()

        connectedDevices.forEach { dev ->
            val key = if (dev.params.isUsb) "usb" else "${dev.params.ip}:${dev.params.port}"
            if (seenKeys.add(key)) {
                result.add(
                    TargetActionInfo(
                        name = dev.lastKnownName.ifBlank { if (dev.params.isUsb) "Dispositivo USB" else dev.params.ip },
                        ip = if (dev.params.isUsb) "USB OTG" else dev.params.ip,
                        port = dev.params.port,
                        isConnected = true,
                        isPaired = true,
                        deviceId = dev.id
                    )
                )
            }
        }

        discoveredHosts.forEach { host ->
            val key = "${host.ip}:${host.port}"
            if (seenKeys.add(key)) {
                result.add(
                    TargetActionInfo(
                        name = host.name,
                        ip = host.ip,
                        port = host.port,
                        isConnected = false,
                        isPaired = pairingManager.isDevicePaired(host.ip),
                        isOnline = monitorStatus[key]?.online
                    )
                )
            }
        }

        val portsByIp = devicePortsByIp
        savedIps.forEach { ip ->
            val defaultPort = portsByIp[ip] ?: (sharedPrefs.getString("last_used_port", "5555")?.toIntOrNull() ?: 5555)
            val key = "$ip:$defaultPort"
            if (seenKeys.add(key) && seenKeys.none { it.startsWith("$ip:") }) {
                result.add(
                    TargetActionInfo(
                        name = deviceNamesByIp[ip] ?: ip,
                        ip = ip,
                        port = defaultPort,
                        isConnected = false,
                        isPaired = pairingManager.isDevicePaired(ip),
                        isOnline = monitorStatus[key]?.online
                    )
                )
            }
        }

        result
    }

    val (parsedIp, parsedPort) = parseTarget(targetInput)
    val canConnect = when {
        isUsbMode -> discoveredUsbDevice != null && discoveredUsbDevice!!.hasPermission
        isVpsMode -> false
        else -> parsedIp.isNotBlank()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = NeuBackground,
                modifier = Modifier
                    .width(300.dp)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 20.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Drawer Brand Header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .neumorphicRaised(
                                    cornerRadius = 13.dp,
                                    shadowOffset = 3.dp,
                                    shadowBlur = 7.dp,
                                    backgroundColor = NeuSurfaceBright
                                )
                                .clip(RoundedCornerShape(13.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.app_logo),
                                contentDescription = "Logo AdbStraker",
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "AdbStraker",
                                color = NeuTextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Controle e Auditoria ADB",
                                color = NeuTextMuted,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Box(
                        modifier = Modifier
                            .neumorphicRaised(
                                cornerRadius = 12.dp,
                                shadowOffset = 3.dp,
                                shadowBlur = 8.dp,
                                backgroundColor = NeuAccentCoral,
                                darkShadowColor = NeuAccentCoral.copy(alpha = 0.4f)
                            )
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.horizontalGradient(listOf(NeuAccentCoralLight, NeuAccentCoral)))
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Menu Principal",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    DrawerMenuCard(
                        icon = Icons.Default.Settings,
                        title = "Configurações e Extras",
                        subtitle = "Temas, padrões, USB→Wi-Fi e logs",
                        isActive = false,
                        iconTint = NeuTextSecondary,
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            activeSubScreen = HomeSubScreen.SETTINGS
                        }
                    )

                    DrawerMenuCard(
                        icon = Icons.Default.Videocam,
                        title = "Espelhar e Gravar Tela",
                        subtitle = "Transmissão ao vivo, controle e captura",
                        isActive = true,
                        iconTint = NeuAccentCoral,
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                        }
                    )

                    DrawerMenuCard(
                        icon = Icons.Default.Radar,
                        title = "Buscar Dispositivos",
                        subtitle = "Encontrar hosts AdbStraker autorizados",
                        isActive = false,
                        iconTint = NeuAccentCoral,
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            activeSubScreen = HomeSubScreen.DISCOVERY
                        }
                    )

                    DrawerMenuCard(
                        icon = Icons.Default.Android,
                        title = "Helper e APKs (USB / Wi-Fi)",
                        subtitle = "Instalar AdbStraker Helper ou APK",
                        isActive = false,
                        iconTint = NeuSuccess,
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            activeSubScreen = HomeSubScreen.COMPANION
                        }
                    )

                    DrawerMenuCard(
                        icon = Icons.Default.FolderOpen,
                        title = "Vídeos e Capturas",
                        subtitle = "Armazenamento local e compartilhamento",
                        isActive = false,
                        iconTint = Color(0xFFD97706),
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            activeSubScreen = HomeSubScreen.RECORDINGS
                        }
                    )

                    DrawerMenuCard(
                        icon = Icons.Default.Lock,
                        title = "Segurança e Auditoria",
                        subtitle = "Diagnóstico real somente leitura e chaves",
                        isActive = false,
                        iconTint = Color(0xFFCA8A04),
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            activeSubScreen = HomeSubScreen.SECURITY
                        }
                    )

                    DrawerMenuCard(
                        icon = Icons.Default.Info,
                        title = "Sobre e Versão (v${BuildConfig.VERSION_NAME})",
                        subtitle = "Atualizações, guia rápido e licença",
                        isActive = false,
                        iconTint = NeuCyanLive,
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            showAboutDialog = true
                        }
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "TEMA RÁPIDO",
                        color = NeuTextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    ThemePresetSelector(
                        selected = selectedTheme,
                        onSelect = onThemeChange
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .neumorphicSunken(cornerRadius = 12.dp, backgroundColor = NeuSurfaceSunken)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "ADB LOCAL // SOMENTE AUTORIZADO",
                            color = NeuTextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp
                        )
                    }
                    Text(
                        text = "Painel de Controle AdbStraker",
                        color = NeuTextMuted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = NeuBackground
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                // 1. Neumorphic Top Header
                CompactTopBar(
                    selectedMode = selectedMode,
                    isConnecting = isConnecting,
                    hasUpdateBadge = hasUpdateBadge,
                    onSelectMode = { mode ->
                        selectedMode = mode
                        if (mode == ConnectionMode.USB) {
                            discoveredUsbDevice = usbAdbManager.findConnectedAdbDevice()
                        }
                    },
                    onOpenAbout = { showAboutDialog = true },
                    onOpenDrawer = { coroutineScope.launch { drawerState.open() } }
                )

                // 2. Update Banner
                if (updateState is UpdateState.Available ||
                    updateState is UpdateState.Downloading ||
                    updateState is UpdateState.ReadyToInstall
                ) {
                    Spacer(modifier = Modifier.height(12.dp))
                    UpdateBanner(
                        state = updateState,
                        onDownload = { info -> coroutineScope.launch { updateManager.downloadUpdate(info) } },
                        onInstall = { file -> updateManager.launchInstaller(file) },
                        onDismiss = { version -> updateManager.dismissVersion(version) },
                        onReset = { updateManager.resetState() }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 3. ADD TARGET / LINK Card (matches Image 4)
                NeumorphicCard(
                    cornerRadius = 22.dp,
                    shadowOffset = 5.dp,
                    shadowBlur = 10.dp,
                    contentPadding = PaddingValues(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "ADICIONAR ALVO / LINK",
                            color = NeuTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp
                        )
                        NeumorphicStatusPill(
                            text = if (isScanningHosts) "Buscando…" else "Pronto (${deviceItems.size})",
                            dotColor = if (isScanningHosts) NeuCyanLive else NeuSuccess,
                            backgroundColor = if (isScanningHosts) NeuSurfaceBright else NeuSuccessSoft
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    ConnectionModeToggleBar(
                        selectedMode = selectedMode,
                        isConnecting = isConnecting,
                        onSelectMode = { mode ->
                            selectedMode = mode
                            if (mode == ConnectionMode.USB) {
                                discoveredUsbDevice = usbAdbManager.findConnectedAdbDevice()
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    if (isVpsMode) {
                        VpsRemotePanel(
                            isConnecting = isConnecting,
                            turnScreenOffOnConnect = turnScreenOffOnConnect,
                            selectedPreset = selectedPreset,
                            onConnect = onConnect
                        )
                    } else if (!isUsbMode) {
                        Text(
                            text = "Alvo (IP:Porta)",
                            color = NeuTextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        NeumorphicTextField(
                            value = targetInput,
                            onValueChange = { targetInput = it },
                            placeholder = "192.168.0.145:5555",
                            enabled = !isConnecting,
                            leadingIcon = Icons.Default.Wifi,
                            trailingContent = {
                                NeumorphicIconButton(
                                    onClick = {
                                        pairingManager.resetState()
                                        showPairingDialog = true
                                    },
                                    icon = Icons.Default.QrCode2,
                                    contentDescription = "Parear por QR ou PIN",
                                    visualSize = 32.dp,
                                    iconSize = 18.dp,
                                    cornerRadius = 9.dp
                                )
                            },
                            modifier = Modifier.testTag("target_address_input")
                        )
                    } else {
                        UsbConnectionCard(
                            discoveredUsbDevice = discoveredUsbDevice,
                            isConnecting = isConnecting,
                            isSwitchingToWireless = isSwitchingToWireless,
                            switchStatusMessage = switchStatusMessage,
                            switchStatusIsError = switchStatusIsError,
                            onRefresh = { discoveredUsbDevice = usbAdbManager.findConnectedAdbDevice() },
                            onRequestPermission = { dev -> usbAdbManager.requestPermission(dev) },
                            onSwitchToWireless = {
                                isSwitchingToWireless = true
                                switchStatusMessage = null
                                coroutineScope.launch {
                                    val result = usbAdbManager.enableWirelessMode(5555)
                                    isSwitchingToWireless = false
                                    result.onSuccess { detectedIp ->
                                        if (detectedIp.isNotBlank()) {
                                            targetInput = "$detectedIp:5555"
                                            saveKnownTarget(detectedIp, 5555)
                                        }
                                        switchStatusIsError = false
                                        switchStatusMessage = if (detectedIp.isNotBlank()) {
                                            "Porta 5555 ativada em $detectedIp! Desconecte o cabo e conecte via Wi-Fi."
                                        } else {
                                            "Porta 5555 ativada! Desconecte o cabo e conecte via Wi-Fi."
                                        }
                                        selectedMode = ConnectionMode.WIFI
                                    }.onFailure { err ->
                                        switchStatusIsError = true
                                        switchStatusMessage = "Erro: ${err.message ?: "Falha ao ativar modo sem fio"}"
                                    }
                                }
                            },
                            onOpenCompanionDeploy = {
                                activeSubScreen = HomeSubScreen.COMPANION
                            }
                        )
                    }
                }

                // Error / Connecting Status Banner
                ConnectionStatusBanner(sessionState = sessionState)

                Spacer(modifier = Modifier.height(14.dp))

                // 4. Primary Coral Raised Button
                ConnectActionButton(
                    isConnecting = isConnecting,
                    isUsbMode = isUsbMode,
                    canConnect = canConnect,
                    onClick = {
                        if (!isUsbMode && parsedIp.isNotBlank()) {
                            saveKnownTarget(parsedIp, parsedPort)
                        }
                        onConnect(parsedIp, parsedPort, selectedPreset, turnScreenOffOnConnect, isUsbMode, false, false, "")
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 5. Auto-Detect & Auto-Reconnect Toggle Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NeumorphicToggleChip(
                        label = "AUTO-DETECT.",
                        isOn = autoDetectEnabled,
                        onToggle = {
                            autoDetectEnabled = !autoDetectEnabled
                            sharedPrefs.edit().putBoolean("auto_detect_hosts", autoDetectEnabled).apply()
                            if (autoDetectEnabled) runQuickHostScan()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("toggle_auto_detect")
                    )
                    NeumorphicToggleChip(
                        label = "AUTO-RECON.",
                        isOn = autoReconnectEnabled,
                        onToggle = {
                            autoReconnectEnabled = !autoReconnectEnabled
                            sharedPrefs.edit().putBoolean("auto_reconnect", autoReconnectEnabled).apply()
                            connectedDevices.forEach { it.session.autoReconnectEnabled = autoReconnectEnabled }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("toggle_auto_retry")
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (!isUsbMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionTile(
                            icon = Icons.Default.Radar,
                            title = if (isScanningHosts) "Buscando…" else "Buscar Hosts",
                            enabled = !isConnecting && !isScanningHosts,
                            onClick = { activeSubScreen = HomeSubScreen.DISCOVERY },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_scan_hosts_button")
                        )
                        QuickActionTile(
                            icon = Icons.Default.QrCode2,
                            title = "Parear",
                            enabled = !isConnecting,
                            onClick = {
                                pairingManager.resetState()
                                showPairingDialog = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_pair_button")
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                NeumorphicSectionLabel(
                    text = "DISPOSITIVOS DETECTADOS (TOQUE)",
                    trailing = {
                        NeumorphicIconButton(
                            onClick = { runQuickHostScan() },
                            enabled = !isScanningHosts,
                            icon = Icons.Default.Refresh,
                            contentDescription = "Atualizar hosts",
                            visualSize = 32.dp,
                            iconSize = 16.dp
                        )
                    }
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (deviceItems.isEmpty()) {
                    NeumorphicCard(
                        cornerRadius = 18.dp,
                        shadowOffset = 3.dp,
                        shadowBlur = 7.dp,
                        contentPadding = PaddingValues(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Nenhum dispositivo salvo ou detectado ainda. Digite IP:Porta acima ou toque em Buscar Hosts.",
                            color = NeuTextMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        deviceItems.forEach { item ->
                            DetectedDeviceCard(
                                item = item,
                                onClick = {
                                    actionDialogRecordingMsg = null
                                    pairingManager.resetState()
                                    selectedActionTarget = item
                                },
                                onDisconnect = if (item.isConnected && item.deviceId != null) {
                                    { onDisconnectDevice(item.deviceId) }
                                } else null
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 7.5 MONITOR EM TEMPO REAL + auto-conexão
                NeumorphicCard(
                    cornerRadius = 22.dp,
                    shadowOffset = 5.dp,
                    shadowBlur = 10.dp,
                    contentPadding = PaddingValues(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "MONITOR EM TEMPO REAL",
                            color = NeuTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp
                        )
                        NeumorphicStatusPill(
                            text = if (monitorOn) "ATIVO · 30s" else "PAUSADO",
                            dotColor = if (monitorOn) NeuCyanLive else NeuTextMuted,
                            backgroundColor = if (monitorOn) NeuSuccessSoft else NeuSurfaceBright
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (monitorStatus.isEmpty()) {
                        Text(
                            text = "Salve um alvo (conectando uma vez) para acompanhar online/offline em tempo real e reconexão automática.",
                            color = NeuTextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        )
                    } else {
                        monitorStatus.values.take(6).forEach { st ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(if (st.online) NeuCyanLive else NeuTextMuted)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${st.name} · ${st.ip}:${st.port}",
                                        color = NeuTextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(st.lastCheckMs)),
                                    color = NeuTextMuted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        NeumorphicButton(
                            onClick = {
                                deviceMonitor?.setMonitorEnabled(!monitorOn)
                                monitorOn = deviceMonitor?.isMonitorEnabled() ?: monitorOn
                            },
                            isOutlinedCoral = !monitorOn,
                            cornerRadius = 12.dp,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        ) {
                            Text(if (monitorOn) "Pausar varredura" else "Ativar varredura", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        NeumorphicButton(
                            onClick = {
                                deviceMonitor?.setAutoConnectOnline(!autoOnline)
                                autoOnline = deviceMonitor?.isAutoConnectOnline() ?: autoOnline
                            },
                            isOutlinedCoral = !autoOnline,
                            cornerRadius = 12.dp,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        ) {
                            Text(if (autoOnline) "Auto-conectar ✓" else "Auto-conectar ✗", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 8. Stream Settings Card
                NeumorphicCard(
                    cornerRadius = 20.dp,
                    shadowOffset = 4.dp,
                    shadowBlur = 8.dp,
                    contentPadding = PaddingValues(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    QualityPresetRow(
                        presets = presets,
                        selectedPreset = selectedPreset,
                        enabled = !isConnecting,
                        onSelect = { index, preset ->
                            selectedPreset = preset
                            sharedPrefs.edit().putInt("last_preset_index", index).apply()
                        }
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = NeuDivider, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(10.dp))

                    ScreenOffRow(
                        checked = turnScreenOffOnConnect,
                        enabled = !isConnecting,
                        onCheckedChange = {
                            turnScreenOffOnConnect = it
                            sharedPrefs.edit().putBoolean("last_screen_off", it).apply()
                        }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "AdbStraker // Controle ADB Local Autorizado",
                    color = NeuTextMuted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // Safe Device Action Dialog (manual pairing, timed record & pull, live view/control)
    selectedActionTarget?.let { target ->
        val matchingManaged = connectedDevices.firstOrNull { dev ->
            (target.deviceId != null && dev.id == target.deviceId) ||
                (!dev.params.isUsb && dev.params.ip == target.ip && dev.params.port == target.port)
        }
        DeviceActionDialog(
            target = target.copy(
                isConnected = matchingManaged != null,
                isPaired = matchingManaged != null || pairingManager.isDevicePaired(target.ip),
                deviceId = matchingManaged?.id
            ),
            pairingManager = pairingManager,
            initialDurationSeconds = defaultRecordSeconds,
            isRecordingBusy = actionDialogRecordingBusy,
            recordingMessage = actionDialogRecordingMsg,
            onDurationChange = { sec ->
                defaultRecordSeconds = sec
                sharedPrefs.edit().putInt("default_record_seconds", sec).apply()
            },
            onOpenQrPairing = {
                selectedActionTarget = null
                pairingManager.resetState()
                showPairingDialog = true
            },
            onPairSuccess = { pairedIp ->
                saveKnownTarget(pairedIp, target.port, target.name)
            },
            onRecordAndPull = { durationSec ->
                val activeDev = matchingManaged
                if (activeDev == null) {
                    Toast.makeText(context, "Conecte ao dispositivo primeiro para gravar", Toast.LENGTH_SHORT).show()
                    return@DeviceActionDialog
                }
                actionDialogRecordingBusy = true
                actionDialogRecordingMsg = "Iniciando gravação de ${durationSec}s…"
                coroutineScope.launch {
                    val outFile = recordingRepository.createVideoFile(activeDev.lastKnownName)
                    val res = activeDev.session.recordScreen(durationSec, outFile) { msg ->
                        actionDialogRecordingMsg = msg
                    }
                    actionDialogRecordingBusy = false
                    res.onSuccess { file ->
                        actionDialogRecordingMsg = "Salvo: ${file.name}"
                        Toast.makeText(context, "Salvo em Vídeos e Capturas", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        actionDialogRecordingMsg = "Erro: ${err.message}"
                    }
                }
            },
            onLaunchLiveView = { viewOnly ->
                selectedActionTarget = null
                if (matchingManaged != null) {
                    onResumeDevice(matchingManaged.id, viewOnly)
                } else {
                    targetInput = "${target.ip}:${target.port}"
                    saveKnownTarget(target.ip, target.port, target.name)
                    onConnect(target.ip, target.port, selectedPreset, turnScreenOffOnConnect, false, viewOnly, false, "")
                }
            },
            onDismiss = {
                selectedActionTarget = null
                actionDialogRecordingMsg = null
            }
        )
    }

    if (showPairingDialog) {
        WirelessPairingDialog(
            pairingManager = pairingManager,
            initialIp = parsedIp,
            onDismiss = { showPairingDialog = false },
            onPairSuccess = { pairedIp ->
                targetInput = "$pairedIp:5555"
                saveKnownTarget(pairedIp, 5555)
                showPairingDialog = false
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            containerColor = NeuSurfaceBright,
            titleContentColor = NeuTextPrimary,
            textContentColor = NeuTextSecondary,
            title = {
                Text(
                    text = "AdbStraker",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = NeuTextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Versão ${BuildConfig.VERSION_NAME} · Apache 2.0",
                        fontSize = 13.sp,
                        color = NeuTextSecondary
                    )
                    UpdateBanner(
                        state = updateState,
                        onDownload = { info -> coroutineScope.launch { updateManager.downloadUpdate(info) } },
                        onInstall = { file -> updateManager.launchInstaller(file) },
                        onDismiss = { version -> updateManager.dismissVersion(version) },
                        onReset = { updateManager.resetState() }
                    )
                    val isChecking = updateState is UpdateState.Checking
                    NeumorphicButton(
                        onClick = { coroutineScope.launch { updateManager.checkForUpdates(force = true) } },
                        enabled = !isChecking,
                        isAccentCoral = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isChecking) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Verificando…", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Buscar atualizações", fontWeight = FontWeight.Bold)
                        }
                    }
                    NeumorphicButton(
                        onClick = {
                            showAboutDialog = false
                            showQuickGuideDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Guia Rápido", fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) {
                    Text("Fechar", color = NeuTextSecondary, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showQuickGuideDialog) {
        AlertDialog(
            onDismissRequest = { showQuickGuideDialog = false },
            containerColor = NeuSurfaceBright,
            titleContentColor = NeuTextPrimary,
            textContentColor = NeuTextSecondary,
            title = {
                Text(
                    text = "Guia Rápido",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = NeuTextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GuideStepCard("Wi-Fi (primeira vez)", "Mesmo Wi-Fi ou Hotspot → Ative Depuração sem fio → Parear (QR ou código 6 dígitos) → Conectar.")
                    GuideStepCard("Cabo USB → Wi-Fi", "Ative Depuração USB → Conecte o cabo OTG → O IP Wi-Fi é salvo automaticamente. Ative 'Configurar Wi-Fi ao desconectar USB' nas Configurações para preparar a porta 5555 (dura até reiniciar o alvo).")
                    GuideStepCard("Auditoria Real", "Conecte um dispositivo autorizado e abra Menu > Segurança e Auditoria para inspecionar falhas reais de configuração sem alterar o sistema.")
                    GuideStepCard("Controles de Espelhamento", "Modo (Controlar / Visualizar) · Res. (720/1280/1920px) · Teclas · Gravar e Captura.")
                }
            },
            confirmButton = {
                TextButton(onClick = { showQuickGuideDialog = false }) {
                    Text("Entendi", color = NeuAccentCoral, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun DrawerMenuCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isActive: Boolean,
    iconTint: Color,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .neumorphicRaised(
                cornerRadius = 16.dp,
                shadowOffset = 3.5.dp,
                shadowBlur = 7.dp,
                backgroundColor = if (isActive) NeuSurfaceBright else NeuSurface,
                darkShadowColor = if (isActive) NeuAccentCoral.copy(alpha = 0.28f) else NeuDarkShadow.copy(alpha = 0.65f)
            )
            .clip(shape)
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) NeuAccentCoralBorder else NeuBorderSoft,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = NeuTextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = NeuTextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DetectedDeviceCard(
    item: TargetActionInfo,
    onClick: () -> Unit,
    onDisconnect: (() -> Unit)?
) {
    val bgColor = if (item.isConnected) NeuSuccessSoft else NeuSurfaceBright
    val borderColor = if (item.isConnected) NeuSuccess.copy(alpha = 0.48f) else NeuBorderSoft
    val shape = RoundedCornerShape(18.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .neumorphicRaised(
                cornerRadius = 18.dp,
                shadowOffset = 4.dp,
                shadowBlur = 8.dp,
                backgroundColor = bgColor
            )
            .clip(shape)
            .border(1.3.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (item.isConnected) NeuSuccess.copy(alpha = 0.16f) else NeuSurfaceSunken),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (item.isConnected) Icons.Default.Smartphone else Icons.Default.PhoneAndroid,
                contentDescription = null,
                tint = if (item.isConnected) NeuSuccess else NeuTextPrimary,
                modifier = Modifier.size(21.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    color = NeuTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                item.isOnline?.let { online ->
                    Spacer(modifier = Modifier.width(7.dp))
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (online) NeuCyanLive else NeuTextMuted)
                    )
                }
                if (item.isConnected) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "[CONECTADO]",
                        color = NeuSuccess,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                } else if (item.isPaired) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "[PAREADO]",
                        color = NeuCyanLive,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (item.isConnected) {
                    "${item.ip}:${item.port} — toque para ver / gravar"
                } else {
                    "${item.ip}:${item.port} — toque para parear ou controlar"
                },
                color = NeuTextSecondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (onDisconnect != null) {
            TextButton(onClick = onDisconnect) {
                Text(
                    text = "Fechar",
                    color = NeuAccentCoral,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun GuideStepCard(title: String, body: String) {
    NeumorphicCard(
        cornerRadius = 12.dp,
        shadowOffset = 2.dp,
        shadowBlur = 4.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = title,
            color = NeuTextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = body,
            color = NeuTextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
    }
}

/**
 * Painel do modo VPS: lista os aparelhos conectados ao AdbStraker Relay
 * (máquina InstaBox), permite iniciar a máquina e conectar à distância.
 * A conexão cria uma ponte local (127.0.0.1:<porta>) e entra no mesmo
 * fluxo de espelhamento ADB/scrcpy já existente.
 */
@Composable
private fun VpsRemotePanel(
    isConnecting: Boolean,
    turnScreenOffOnConnect: Boolean,
    selectedPreset: StreamQualityPreset,
    onConnect: (ip: String, port: Int, preset: StreamQualityPreset, turnScreenOff: Boolean, isUsb: Boolean, viewOnly: Boolean, isVps: Boolean, displayName: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var machineState by remember { mutableStateOf<String?>(null) }
    var startingMachine by remember { mutableStateOf(false) }
    var autoStartAttempted by remember { mutableStateOf(false) }
    var devices by remember { mutableStateOf<List<RelayDevice>>(emptyList()) }
    var vpsStatus by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val registryStore = remember { DeviceRegistryStore(context) }

    LaunchedEffect(Unit) {
        while (true) {
            try {
                val live = InstaBoxClient.relayDevices(BuildConfig.VPS_RELAY_URL)
                // Mescla o estado vivo do relé com o HISTÓRICO LOCAL: os
                // aparelhos já conectados ficam SEMPRE visíveis, online ou
                // offline, com a última hora vista em minúsculas.
                val merged = DeviceRegistry.mergeDevices(live, registryStore.load())
                devices = merged
                registryStore.save(merged.filter { it.online || it.lastSeen != null })
                machineState = InstaBoxClient.machineState(
                    BuildConfig.INSTABOX_MACHINE_ID,
                    BuildConfig.INSTABOX_API_KEY
                )
                // A máquina pausou? O app acorda sozinho — e, se a plataforma
                // devolver 409 machine_cooldown (plano Free), continua
                // tentando a cada 30 s com mensagem clara.
                if (machineState == "suspended" && !startingMachine && !autoStartAttempted) {
                    autoStartAttempted = true
                    startingMachine = true
                    vpsStatus = "Máquina em pausa — acordando automaticamente…"
                    val cooldownDeadline = System.currentTimeMillis() + 12 * 60_000L
                    var woke = false
                    while (System.currentTimeMillis() < cooldownDeadline) {
                        val ok = withContext(Dispatchers.IO) {
                            InstaBoxClient.startMachine(
                                BuildConfig.INSTABOX_MACHINE_ID,
                                BuildConfig.INSTABOX_API_KEY,
                                maxWaitMs = 60_000
                            )
                        }
                        if (ok) {
                            woke = true
                            break
                        }
                        vpsStatus = "A máquina está no «resfriamento» do plano Free — tentando de novo automaticamente…"
                        delay(30_000)
                    }
                    machineState = InstaBoxClient.machineState(
                        BuildConfig.INSTABOX_MACHINE_ID,
                        BuildConfig.INSTABOX_API_KEY
                    )
                    vpsStatus = if (woke) {
                        "Máquina acordada automaticamente!"
                    } else {
                        "Não consegui acordar a máquina agora — toque em INICIAR."
                    }
                    startingMachine = false
                }
            } catch (_: Throwable) {}
            delay(8_000)
        }
    }

    Text(
        text = "Acesso à distância (VPS)",
        color = NeuTextSecondary,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold
    )
    Spacer(modifier = Modifier.height(6.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NeumorphicStatusPill(
            text = when {
                machineState == "running" -> "MÁQUINA NO AR"
                machineState == "suspended" -> "MÁQUINA EM PAUSA"
                machineState == null -> "MÁQUINA: ?"
                else -> "MÁQUINA: ${(machineState ?: "?").uppercase(Locale.US)}"
            },
            dotColor = if (machineState == "running") NeuSuccess else NeuAccentCoral,
            backgroundColor = if (machineState == "running") NeuSuccessSoft else NeuSurfaceBright
        )
        NeumorphicButton(
            onClick = {
                if (startingMachine) return@NeumorphicButton
                startingMachine = true
                scope.launch {
                    vpsStatus = "Iniciando a máquina InstaBox…"
                    val ok = withContext(Dispatchers.IO) {
                        InstaBoxClient.startMachine(
                            BuildConfig.INSTABOX_MACHINE_ID,
                            BuildConfig.INSTABOX_API_KEY
                        )
                    }
                    machineState = if (ok) "running" else machineState
                    vpsStatus = if (ok) {
                        "Máquina no ar! Aguarde o Helper aparecer na lista."
                    } else {
                        "Falha ao iniciar a máquina — verifique a conta InstaBox e tente de novo."
                    }
                    startingMachine = false
                }
            },
            isOutlinedCoral = machineState != "running",
            cornerRadius = 12.dp,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = if (startingMachine) "INICIANDO…" else "INICIAR",
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    if (devices.isEmpty()) {
        Text(
            text = "Nenhum aparelho ainda. Instale o Helper no alvo (menu «Helper e APKs») — ele aparece aqui automaticamente e continua listado mesmo depois de offline.",
            color = NeuTextMuted,
            fontSize = 10.5.sp,
            lineHeight = 14.sp
        )
    } else {
        devices.forEach { dev ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .neumorphicRaised(cornerRadius = 14.dp, backgroundColor = NeuSurfaceBright)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (dev.online) "●" else "○",
                            color = if (dev.online) NeuSuccess else NeuTextMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = dev.name,
                            color = if (dev.online) NeuTextPrimary else NeuTextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = if (dev.online) {
                            "ID ${dev.device.takeLast(10)} · ${if (dev.busy) "EM USO" else "LIVRE"}" +
                                when (dev.adb5555) {
                                    true -> " · adb pronto"
                                    false -> " · porta 5555 ausente (reative via usb/wi-fi)"
                                    null -> ""
                                }
                        } else {
                            "offline — visto pela última vez: " +
                                DeviceRegistry.formatLowercase(dev.lastSeen)
                        },
                        color = NeuTextMuted,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
                NeumorphicButton(
                    onClick = {
                        if (isConnecting || dev.busy || !dev.online) return@NeumorphicButton
                        scope.launch {
                            try {
                                val bridge = VpsBridges.connectTo(
                                    deviceId = dev.device,
                                    relayUrl = BuildConfig.VPS_RELAY_URL,
                                    token = BuildConfig.VPS_RELAY_TOKEN,
                                    onStatus = { msg -> vpsStatus = msg }
                                )
                                val port = bridge.start()
                                onConnect(
                                    "127.0.0.1",
                                    port,
                                    selectedPreset,
                                    turnScreenOffOnConnect,
                                    false,
                                    false,
                                    true,
                                    dev.name
                                )
                            } catch (e: Throwable) {
                                vpsStatus = e.message ?: "Falha ao conectar via VPS."
                            }
                        }
                    },
                    isOutlinedCoral = true,
                    cornerRadius = 12.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = when {
                            dev.busy -> "EM USO"
                            !dev.online -> "OFFLINE"
                            else -> "CONECTAR"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
    }

    vpsStatus?.let { st ->
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = st,
            color = NeuTextSecondary,
            fontSize = 10.5.sp,
            lineHeight = 14.sp
        )
    }

    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = "Lembre: o acesso VPS usa o ADB na porta 5555 do alvo — reative via USB/Wi-Fi se o aparelho reiniciou. Durante a sessão, o app mantém a máquina acordada automaticamente.",
        color = NeuTextMuted,
        fontSize = 9.5.sp,
        lineHeight = 12.sp
    )
}
