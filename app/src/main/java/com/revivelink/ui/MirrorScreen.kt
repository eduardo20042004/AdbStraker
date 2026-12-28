package com.revivelink.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.revivelink.R
import com.revivelink.control.ControlMessage
import com.revivelink.data.RecordingRepository
import com.revivelink.scrcpy.ManagedDevice
import com.revivelink.scrcpy.ScrcpySession
import com.revivelink.BuildConfig
import com.revivelink.scrcpy.SessionState
import com.revivelink.vps.InstaBoxClient
import com.revivelink.ui.theme.NeuAccentCoral
import com.revivelink.ui.theme.NeuAccentCoralBorder
import com.revivelink.ui.theme.NeuAccentCoralSoft
import com.revivelink.ui.theme.NeuBackground
import com.revivelink.ui.theme.NeuBorderSoft
import com.revivelink.ui.theme.NeuCyanLive
import com.revivelink.ui.theme.NeuDivider
import com.revivelink.ui.theme.NeuSuccess
import com.revivelink.ui.theme.NeuSurface
import com.revivelink.ui.theme.NeuSurfaceBright
import com.revivelink.ui.theme.NeuSurfaceSunken
import com.revivelink.ui.theme.NeuTextMuted
import com.revivelink.ui.theme.NeuTextPrimary
import com.revivelink.ui.theme.NeuTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@SuppressLint("ClickableViewAccessibility")
@Composable
fun MirrorScreen(
    deviceId: String,
    session: ScrcpySession,
    targetIp: String,
    targetPort: Int,
    preset: StreamQualityPreset,
    initialScreenOff: Boolean = true,
    isUsb: Boolean = false,
    initialViewOnly: Boolean = false,
    isVps: Boolean = false,
    onFullscreenChange: (Boolean) -> Unit = {},
    connectedDevices: List<ManagedDevice> = emptyList(),
    onSwitchDevice: (String) -> Unit = {},
    onAddDevice: () -> Unit = {},
    onDisconnect: () -> Unit,
    onDisconnectDevice: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val coroutineScope = rememberCoroutineScope()
    val recordingRepository = remember { RecordingRepository(context) }
    val sharedPrefs = remember { context.getSharedPreferences("AdbStrakerPrefs", Context.MODE_PRIVATE) }

    val sessionState by session.state.collectAsState()
    val fps by session.fps.collectAsState()
    val droppedFrames by session.droppedFrames.collectAsState()
    val isRecording by session.isRecording.collectAsState()
    val currentMaxSize by session.currentMaxSize.collectAsState()
    val detectedWifiIp by session.detectedWifiIp.collectAsState()

    var showDeviceSwitcher by remember { mutableStateOf(false) }
    var isViewOnly by remember(deviceId, initialViewOnly) { mutableStateOf(initialViewOnly) }
    var isFullscreen by remember(deviceId) { mutableStateOf(false) }
    var touchShield by remember(deviceId) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(isFullscreen) {
        onFullscreenChange(isFullscreen)
    }
    var isPhysicalScreenOff by remember(deviceId) { mutableStateOf(initialScreenOff) }
    var showFileManager by remember { mutableStateOf(false) }
    var selectedCapPx by remember(deviceId) {
        val saved = sharedPrefs.getInt("preferred_cap_px", preset.maxSize)
        mutableIntStateOf(if (saved in listOf(720, 1280, 1920)) saved else preset.maxSize.coerceIn(720, 1920))
    }

    LaunchedEffect(currentMaxSize) {
        if (currentMaxSize in listOf(720, 1280, 1920)) {
            selectedCapPx = currentMaxSize
        }
    }

    LaunchedEffect(deviceId, sessionState) {
        if (sessionState is SessionState.Connected) {
            delay(450)
            if (isPhysicalScreenOff) {
                session.controller?.setScreenPowerMode(false)
            }
            session.pushLocalClipboardToRemote()
        }
    }

    // Sessão VPS: renova o activity lease para a máquina InstaBox não pausar no meio
    LaunchedEffect(deviceId, sessionState, isVps) {
        if (isVps && sessionState is SessionState.Connected) {
            while (true) {
                delay(25 * 60 * 1000L)
                try {
                    val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        InstaBoxClient.renewLease(
                            BuildConfig.INSTABOX_MACHINE_ID,
                            BuildConfig.INSTABOX_API_KEY
                        )
                    }
                    if (!ok) {
                        com.revivelink.data.AppLogBuffer.add(
                            "MirrorScreen",
                            "Lease VPS não renovado — a máquina pode ter sido desligada.",
                            isError = true
                        )
                    }
                } catch (_: Throwable) {}
            }
        }
    }

    DisposableEffect(deviceId) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose {
            session.notifySurfaceDestroyed()
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                coroutineScope.launch {
                    delay(450)
                    session.pushLocalClipboardToRemote()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val state = sessionState
    val isConnected = state is SessionState.Connected
    val isConnecting = state is SessionState.Connecting
    val deviceTitle = if (state is SessionState.Connected && state.deviceName.isNotBlank()) {
        state.deviceName
    } else {
        connectedDevices.firstOrNull { it.id == deviceId }?.lastKnownName ?: targetIp
    }
    val videoRatio = if (state is SessionState.Connected && state.height > 0) {
        state.width.toFloat() / state.height.toFloat()
    } else {
        9f / 19.5f
    }

    // ---- Video viewport zoom / fill controls ----
    var scaleMode by remember(deviceId) { mutableStateOf(VideoScaleMode.FIT) }
    var videoTransform by remember(deviceId) { mutableStateOf(VideoTransform()) }
    var viewportSize by remember { mutableStateOf(android.util.Size(0, 0)) }
    var videoSurfaceView by remember { mutableStateOf<SurfaceView?>(null) }

    fun applyVideoTransform() {
        val view = videoSurfaceView ?: return
        val lw = view.width.toFloat()
        val lh = view.height.toFloat()
        if (lw < 1f || lh < 1f) return
        val vpW = viewportSize.width.toFloat()
        val vpH = viewportSize.height.toFloat()
        if (vpW < 1f || vpH < 1f) return
        view.pivotX = lw / 2f
        view.pivotY = lh / 2f
        val zoom = videoTransform.zoom.coerceIn(1f, 6f)
        when (scaleMode) {
            VideoScaleMode.FIT -> {
                view.scaleX = zoom
                view.scaleY = zoom
            }
            VideoScaleMode.FILL -> {
                val base = maxOf(vpW / lw, vpH / lh)
                view.scaleX = base * zoom
                view.scaleY = base * zoom
            }
            VideoScaleMode.STRETCH -> {
                view.scaleX = (vpW / lw) * zoom
                view.scaleY = (vpH / lh) * zoom
            }
        }
        val scaledW = lw * view.scaleX
        val scaledH = lh * view.scaleY
        val maxX = maxOf(0f, (scaledW - vpW) / 2f)
        val maxY = maxOf(0f, (scaledH - vpH) / 2f)
        view.translationX = videoTransform.panX.coerceIn(-maxX, maxX)
        view.translationY = videoTransform.panY.coerceIn(-maxY, maxY)
    }

    androidx.compose.runtime.LaunchedEffect(scaleMode, videoTransform, videoRatio, isConnected) {
        applyVideoTransform()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (isFullscreen) Color.Black else NeuBackground)
            .then(
                if (isFullscreen) Modifier else Modifier
                    .windowInsetsPadding(
                        WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top)
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!isFullscreen) {
        // 1. Header matching reference Image 1
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .neumorphicRaised(
                            cornerRadius = 11.dp,
                            shadowOffset = 3.dp,
                            shadowBlur = 6.dp,
                            backgroundColor = NeuSurfaceBright
                        )
                        .clip(RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "AdbStraker",
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "ADB-STRAKER",
                        color = NeuTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = "Sistema de Controle ADB",
                        color = NeuTextMuted,
                        fontSize = 11.sp
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                NeumorphicIconButton(
                    onClick = { isViewOnly = !isViewOnly },
                    icon = if (isViewOnly) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = if (isViewOnly) "Desbloquear controle (permitir ações)" else "Bloquear — só assistir",
                    isActive = isViewOnly,
                    activeColor = NeuCyanLive,
                    visualSize = 38.dp,
                    iconSize = 17.dp,
                    cornerRadius = 11.dp,
                    modifier = Modifier.testTag("mirror_lock_button")
                )
                NeumorphicIconButton(
                    onClick = { isFullscreen = !isFullscreen },
                    icon = Icons.Default.Fullscreen,
                    contentDescription = "Tela cheia (vídeo expande por toda a tela)",
                    visualSize = 38.dp,
                    iconSize = 17.dp,
                    cornerRadius = 11.dp,
                    modifier = Modifier.testTag("mirror_fullscreen_button")
                )
                NeumorphicIconButton(
                    onClick = {
                        if (session.adbManager.isConnected) {
                            showFileManager = true
                        } else {
                            Toast.makeText(context, "Conecte ao dispositivo para gerir ficheiros", Toast.LENGTH_SHORT).show()
                        }
                    },
                    icon = Icons.Default.FolderOpen,
                    contentDescription = "Ficheiros do alvo",
                    isCircle = true,
                    visualSize = 36.dp,
                    iconSize = 18.dp,
                    modifier = Modifier.testTag("mirror_files_button")
                )
                NeumorphicIconButton(
                    onClick = onAddDevice,
                    icon = Icons.Default.Add,
                    contentDescription = "Voltar ou adicionar dispositivo",
                    isCircle = true,
                    visualSize = 36.dp,
                    iconSize = 18.dp,
                    modifier = Modifier.testTag("mirror_add_device_button")
                )
                NeumorphicIconButton(
                    onClick = onDisconnect,
                    icon = Icons.Default.Close,
                    contentDescription = "Desconectar e fechar",
                    isCircle = true,
                    visualSize = 36.dp,
                    iconSize = 18.dp,
                    modifier = Modifier.testTag("mirror_close_button")
                )
            }
        }

        // 2. Seletor de dispositivo
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .neumorphicSunken(cornerRadius = 14.dp, backgroundColor = NeuSurfaceSunken)
                    .border(1.dp, NeuBorderSoft, RoundedCornerShape(14.dp))
                    .clickable { showDeviceSwitcher = !showDeviceSwitcher }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Smartphone,
                    contentDescription = null,
                    tint = NeuTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "$deviceTitle · ${if (isUsb) "USB OTG" else "Wi-Fi"}" +
                        if (isUsb && !detectedWifiIp.isNullOrBlank()) " · IP $detectedWifiIp" else "",
                    color = NeuTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Trocar dispositivo",
                    tint = NeuTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            androidx.compose.material3.DropdownMenu(
                expanded = showDeviceSwitcher,
                onDismissRequest = { showDeviceSwitcher = false },
                modifier = Modifier.background(NeuSurfaceBright)
            ) {
                connectedDevices.forEach { dev ->
                    val isActive = dev.id == deviceId
                    androidx.compose.material3.DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatusDot(active = dev.session.isSessionAlive())
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = dev.lastKnownName,
                                    fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Medium,
                                    color = NeuTextPrimary
                                )
                            }
                        },
                        onClick = {
                            showDeviceSwitcher = false
                            if (!isActive) onSwitchDevice(dev.id)
                        }
                    )
                }
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = NeuAccentCoral, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Adicionar / Trocar", color = NeuAccentCoral, fontWeight = FontWeight.Bold)
                        }
                    },
                    onClick = {
                        showDeviceSwitcher = false
                        onAddDevice()
                    }
                )
            }
        }

        }

        if (!isFullscreen) {
        // 3. Título do modo + status
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (isViewOnly) "Apenas visualizar" else "Controle remoto",
                color = NeuTextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.4).sp
            )
            Text(
                text = "$deviceTitle · H.264 / MediaCodec · máx. ${selectedCapPx}px",
                color = NeuTextSecondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isRecording -> NeuAccentCoral
                                isConnected -> NeuCyanLive
                                isConnecting -> Color(0xFFF59E0B)
                                else -> NeuTextMuted
                            }
                        )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when {
                        isRecording -> "GRAV."
                        isConnected -> "AO VIVO"
                        isConnecting -> "CONECT."
                        state is SessionState.Error -> "ERRO"
                        else -> "PARADO"
                    },
                    color = if (isRecording) NeuAccentCoral else NeuCyanLive,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = deviceTitle,
                    color = NeuTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isConnected) {
                    Text(
                        text = "${fps}fps" + if (droppedFrames > 0) " · -${droppedFrames}" else "",
                        color = NeuTextSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isConnected || isRecording) NeuAccentCoralSoft else NeuSurfaceSunken)
                        .border(1.dp, if (isConnected || isRecording) NeuAccentCoralBorder else NeuDivider, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (isRecording) "GRAV." else if (isConnected) "AO VIVO" else "INATIVO",
                        color = if (isConnected || isRecording) NeuAccentCoral else NeuTextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        }

        // 4. Viewport de vídeo
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onSizeChanged { viewportSize = android.util.Size(it.width, it.height) }
                .then(
                    if (isFullscreen) Modifier else Modifier
                        .neumorphicSunken(cornerRadius = 18.dp, backgroundColor = NeuSurfaceSunken)
                        .border(1.dp, NeuBorderSoft, RoundedCornerShape(18.dp))
                )
                .then(if (isFullscreen) Modifier else Modifier.padding(8.dp))
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            // Subtle viewfinder corner brackets
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 2.5.dp.toPx()
                val arm = 22.dp.toPx()
                val c = Color(0xFF94A3B8).copy(alpha = 0.7f)
                // Top-left
                drawLine(c, Offset(0f, 0f), Offset(arm, 0f), stroke)
                drawLine(c, Offset(0f, 0f), Offset(0f, arm), stroke)
                // Top-right
                drawLine(c, Offset(size.width, 0f), Offset(size.width - arm, 0f), stroke)
                drawLine(c, Offset(size.width, 0f), Offset(size.width, arm), stroke)
                // Bottom-left
                drawLine(c, Offset(0f, size.height), Offset(arm, size.height), stroke)
                drawLine(c, Offset(0f, size.height), Offset(0f, size.height - arm), stroke)
                // Bottom-right
                drawLine(c, Offset(size.width, size.height), Offset(size.width - arm, size.height), stroke)
                drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - arm), stroke)
            }

            key(deviceId) {
                AndroidView(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .aspectRatio(videoRatio),
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            isClickable = true
                            isFocusable = true
                            videoSurfaceView = this

                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    post { applyVideoTransform() }
                                    if (session.isSessionAlive()) {
                                        session.onSurfaceRestored(holder.surface)
                                    } else {
                                        if (isUsb) {
                                            session.connectUsb(
                                                surface = holder.surface,
                                                maxSize = selectedCapPx,
                                                bitRate = preset.bitRate,
                                                maxFps = preset.maxFps
                                            )
                                        } else {
                                            session.connect(
                                                host = targetIp,
                                                port = targetPort,
                                                surface = holder.surface,
                                                maxSize = selectedCapPx,
                                                bitRate = preset.bitRate,
                                                maxFps = preset.maxFps
                                            )
                                        }
                                    }
                                }

                                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                                    session.coordinateTransformer.updateDimensions(
                                        videoW = session.scrcpyVideoWidth,
                                        videoH = session.scrcpyVideoHeight,
                                        containerW = width,
                                        containerH = height
                                    )
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    session.notifySurfaceDestroyed()
                                }
                            })

                            var lastMoveTimestamp = 0L
                            val moveThrottleMs = 8L

                            // Pinch-zoom / pan / double-tap state (2-finger gestures
                            // never reach the target; 1-finger always controls)
                            var pinchStartSpan = 0f
                            var pinchStartZoom = 1f
                            var pinchStartPanX = 0f
                            var pinchStartPanY = 0f
                            var pinchStartCx = 0f
                            var pinchStartCy = 0f
                            var lastDoubleTapTime = 0L

                            fun spanOf(event: MotionEvent): Float {
                                val dx = event.getX(0) - event.getX(1)
                                val dy = event.getY(0) - event.getY(1)
                                return kotlin.math.sqrt(dx * dx + dy * dy)
                            }

                            setOnTouchListener { v, event ->
                                if (isViewOnly || touchShield) {
                                    // Bloqueado: engole tudo, exceto duplo-toque (alterna tela cheia)
                                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                                        val now = android.os.SystemClock.uptimeMillis()
                                        if (now - lastDoubleTapTime < 320L) {
                                            lastDoubleTapTime = 0L
                                            isFullscreen = !isFullscreen
                                        } else {
                                            lastDoubleTapTime = now
                                        }
                                    }
                                    return@setOnTouchListener false
                                }

                                // Double-tap toggles FIT <-> FILL (reset zoom)
                                if (event.actionMasked == MotionEvent.ACTION_DOWN && event.pointerCount == 1) {
                                    val now = android.os.SystemClock.uptimeMillis()
                                    if (now - lastDoubleTapTime < 320L) {
                                        lastDoubleTapTime = 0L
                                        if (videoTransform.zoom > 1.01f || scaleMode != VideoScaleMode.FIT) {
                                            scaleMode = VideoScaleMode.FIT
                                        } else {
                                            scaleMode = VideoScaleMode.FILL
                                        }
                                        videoTransform = VideoTransform()
                                        applyVideoTransform()
                                        return@setOnTouchListener true
                                    }
                                    lastDoubleTapTime = now
                                }

                                // Two fingers = pinch zoom + pan (local only)
                                if (event.pointerCount >= 2) {
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_POINTER_DOWN -> {
                                            pinchStartSpan = spanOf(event).coerceAtLeast(1f)
                                            pinchStartZoom = videoTransform.zoom
                                            pinchStartPanX = videoTransform.panX
                                            pinchStartPanY = videoTransform.panY
                                            pinchStartCx = (event.getX(0) + event.getX(1)) / 2f
                                            pinchStartCy = (event.getY(0) + event.getY(1)) / 2f
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            val span = spanOf(event).coerceAtLeast(1f)
                                            val newZoom = (pinchStartZoom * (span / pinchStartSpan)).coerceIn(1f, 6f)
                                            val cx = (event.getX(0) + event.getX(1)) / 2f
                                            val cy = (event.getY(0) + event.getY(1)) / 2f
                                            videoTransform = VideoTransform(
                                                zoom = newZoom,
                                                panX = pinchStartPanX + (cx - pinchStartCx),
                                                panY = pinchStartPanY + (cy - pinchStartCy)
                                            )
                                            applyVideoTransform()
                                        }
                                    }
                                    return@setOnTouchListener true
                                }

                                val ctrl = session.controller
                                val videoW = session.scrcpyVideoWidth
                                val videoH = session.scrcpyVideoHeight

                                if (ctrl != null && videoW > 0 && videoH > 0) {
                                    session.coordinateTransformer.updateDimensions(
                                        videoW = videoW,
                                        videoH = videoH,
                                        containerW = v.width,
                                        containerH = v.height
                                    )

                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                                            val index = event.actionIndex
                                            val pt = session.coordinateTransformer.toTargetCoordinates(event.getX(index), event.getY(index))
                                            if (pt != null) {
                                                ctrl.sendTouchEvent(
                                                    ControlMessage.ACTION_DOWN,
                                                    event.getPointerId(index).toLong(),
                                                    pt.x, pt.y, videoW, videoH, event.getPressure(index)
                                                )
                                            }
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            val now = android.os.SystemClock.uptimeMillis()
                                            if (now - lastMoveTimestamp >= moveThrottleMs) {
                                                lastMoveTimestamp = now
                                                for (index in 0 until event.pointerCount) {
                                                    val pt = session.coordinateTransformer.toTargetCoordinates(event.getX(index), event.getY(index))
                                                    if (pt != null) {
                                                        ctrl.sendTouchEvent(
                                                            ControlMessage.ACTION_MOVE,
                                                            event.getPointerId(index).toLong(),
                                                            pt.x, pt.y, videoW, videoH, event.getPressure(index)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                                            val index = event.actionIndex
                                            val pt = session.coordinateTransformer.toTargetCoordinates(event.getX(index), event.getY(index))
                                            if (pt != null) {
                                                ctrl.sendTouchEvent(
                                                    ControlMessage.ACTION_UP,
                                                    event.getPointerId(index).toLong(),
                                                    pt.x, pt.y, videoW, videoH, 0f
                                                )
                                            }
                                        }
                                        MotionEvent.ACTION_CANCEL -> {
                                            for (index in 0 until event.pointerCount) {
                                                val pt = session.coordinateTransformer.toTargetCoordinates(event.getX(index), event.getY(index))
                                                if (pt != null) {
                                                    ctrl.sendTouchEvent(
                                                        ControlMessage.ACTION_UP,
                                                        event.getPointerId(index).toLong(),
                                                        pt.x, pt.y, videoW, videoH, 0f
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    true
                                } else {
                                    false
                                }
                            }
                        }
                    }
                )
            }

            // Clean connecting/error overlay when stream isn't active yet
            androidx.compose.animation.AnimatedVisibility(visible = !isConnected, enter = fadeIn(), exit = fadeOut()) {
                NeumorphicCard(
                    cornerRadius = 16.dp,
                    backgroundColor = NeuSurfaceBright.copy(alpha = 0.94f),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isConnecting) {
                            CircularProgressIndicator(
                                color = NeuAccentCoral,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                        Text(
                            text = when (state) {
                                is SessionState.Connecting -> state.step
                                is SessionState.Error -> state.message
                                else -> "Toque em INICIAR para transmitir"
                            },
                            color = NeuTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Indicador de bloqueio (só assistir)
            if (isViewOnly) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "SÓ ASSISTIR · duplo toque = tela cheia",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Escudo anti-toque: cobre o vídeo e engole toques (duplo-toque remove)
            if (MirrorTouchPolicy.shieldVisible(touchShield, isConnected)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xCC0B1220))
                        .clickable(enabled = true, indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {},
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = NeuCyanLive,
                            modifier = Modifier.size(42.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "ESCUDO ANTI-TOQUE",
                            color = NeuTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Nenhum toque é enviado ao alvo enquanto o escudo estiver ativo.",
                            color = NeuTextMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        NeumorphicButton(
                            onClick = { touchShield = false },
                            isOutlinedCoral = true,
                            cornerRadius = 12.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text("REMOVER ESCUDO", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }

            // Controles flutuantes em tela cheia
            if (isFullscreen) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeumorphicIconButton(
                        onClick = { isViewOnly = !isViewOnly },
                        icon = if (isViewOnly) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = if (isViewOnly) "Desbloquear controle" else "Bloquear (só assistir)",
                        isActive = isViewOnly,
                        activeColor = NeuCyanLive,
                        visualSize = 34.dp,
                        iconSize = 15.dp,
                        cornerRadius = 10.dp
                    )
                    NeumorphicIconButton(
                        onClick = {
                            isPhysicalScreenOff = !isPhysicalScreenOff
                            session.controller?.setScreenPowerMode(!isPhysicalScreenOff)
                        },
                        icon = if (isPhysicalScreenOff) Icons.Default.DarkMode else Icons.Default.LightMode,
                        contentDescription = "Desligar/ligar visor do alvo",
                        isActive = isPhysicalScreenOff,
                        activeColor = NeuCyanLive,
                        visualSize = 34.dp,
                        iconSize = 15.dp,
                        cornerRadius = 10.dp
                    )
                    NeumorphicIconButton(
                        onClick = { isFullscreen = false },
                        icon = Icons.Default.Close,
                        contentDescription = "Sair da tela cheia",
                        visualSize = 34.dp,
                        iconSize = 15.dp,
                        cornerRadius = 10.dp
                    )
                }
            }
        }

        if (!isFullscreen) {
        // 5. Seletor MODO
        ControlLabeledRow(label = "MODO") {
            NeumorphicButton(
                onClick = { isViewOnly = false },
                isOutlinedCoral = !isViewOnly,
                cornerRadius = 12.dp,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .testTag("mode_remote_control")
            ) {
                Text("Controle remoto", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            NeumorphicButton(
                onClick = { isViewOnly = true },
                isOutlinedCoral = isViewOnly,
                cornerRadius = 12.dp,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .testTag("mode_view_only")
            ) {
                Text("Apenas ver", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            NeumorphicButton(
                onClick = { touchShield = !touchShield },
                isOutlinedCoral = touchShield,
                cornerRadius = 12.dp,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .testTag("mode_touch_shield")
            ) {
                Text("Escudo", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        Text(
            text = "Combináveis: «Apenas ver» trava os SEUS toques; «Escudo» cobre o vídeo no controlador (duplo-toque remove); ícone lua DESLIGA O VISOR do alvo (nada visível lá). Ative os três juntos se quiser.",
            color = NeuTextMuted,
            fontSize = 9.5.sp,
            lineHeight = 12.sp
        )

        // 6. Seletor RES. (720px / 1280px / 1920px máx.)
        ControlLabeledRow(label = "RES.") {
            listOf(720, 1280, 1920).forEach { capPx ->
                val selected = selectedCapPx == capPx
                NeumorphicButton(
                    onClick = {
                        selectedCapPx = capPx
                        sharedPrefs.edit().putInt("preferred_cap_px", capPx).apply()
                        session.switchMaxSize(capPx)
                    },
                    isOutlinedCoral = selected,
                    cornerRadius = 12.dp,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("cap_${capPx}_button")
                ) {
                    Text("${capPx}px máx.", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }

        // 7. Seletor ESCALA (expandir/preencher/esticar) + zoom por pinça
        ControlLabeledRow(label = "ESCALA") {
            listOf(
                VideoScaleMode.FIT to "Ajustar",
                VideoScaleMode.FILL to "Preencher",
                VideoScaleMode.STRETCH to "Esticar"
            ).forEach { (mode, label) ->
                NeumorphicButton(
                    onClick = {
                        scaleMode = mode
                        videoTransform = VideoTransform()
                        applyVideoTransform()
                    },
                    isOutlinedCoral = scaleMode == mode,
                    cornerRadius = 12.dp,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("scale_${mode.name.lowercase()}_button")
                ) {
                    Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            NeumorphicIconButton(
                onClick = {
                    scaleMode = VideoScaleMode.FIT
                    videoTransform = VideoTransform()
                    applyVideoTransform()
                },
                icon = Icons.Default.Close,
                contentDescription = "Redefinir zoom",
                visualSize = 38.dp,
                iconSize = 16.dp,
                cornerRadius = 11.dp
            )
        }

        // 8. Barra rápida de TECLAS
        ControlLabeledRow(label = "TECLAS") {
            NeumorphicIconButton(
                onClick = { session.controller?.sendPower() },
                icon = Icons.Default.PowerSettingsNew,
                contentDescription = "Energia",
                tint = NeuAccentCoral,
                visualSize = 38.dp,
                iconSize = 18.dp,
                cornerRadius = 11.dp,
                modifier = Modifier.weight(1f)
            )
            NeumorphicIconButton(
                onClick = {
                    isPhysicalScreenOff = !isPhysicalScreenOff
                    session.controller?.setScreenPowerMode(!isPhysicalScreenOff)
                },
                icon = if (isPhysicalScreenOff) Icons.Default.DarkMode else Icons.Default.LightMode,
                contentDescription = if (isPhysicalScreenOff) "Ligar visor alvo" else "Desligar visor alvo",
                isActive = isPhysicalScreenOff,
                activeColor = NeuCyanLive,
                visualSize = 38.dp,
                iconSize = 18.dp,
                cornerRadius = 11.dp,
                modifier = Modifier.weight(1f)
            )
            NeumorphicIconButton(
                onClick = { session.controller?.sendBack() },
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Voltar",
                visualSize = 38.dp,
                iconSize = 18.dp,
                cornerRadius = 11.dp,
                modifier = Modifier.weight(1f)
            )
            NeumorphicIconButton(
                onClick = { session.controller?.sendHome() },
                icon = Icons.Default.Home,
                contentDescription = "Início",
                visualSize = 38.dp,
                iconSize = 16.dp,
                cornerRadius = 11.dp,
                modifier = Modifier.weight(1f)
            )
            NeumorphicIconButton(
                onClick = { session.controller?.sendRecents() },
                icon = Icons.Default.CropSquare,
                contentDescription = "Recentes",
                visualSize = 38.dp,
                iconSize = 18.dp,
                cornerRadius = 11.dp,
                modifier = Modifier.weight(1f)
            )
            NeumorphicIconButton(
                onClick = {
                    if (!isConnected) return@NeumorphicIconButton
                    coroutineScope.launch {
                        val file = recordingRepository.createScreenshotFile(deviceTitle)
                        val res = session.captureScreenshot(file)
                        res.onSuccess {
                            Toast.makeText(context, "Captura salva", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            Toast.makeText(context, "Falha na captura: ${err.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = isConnected,
                icon = Icons.Default.CameraAlt,
                contentDescription = "Salvar captura",
                isActive = false,
                tint = NeuTextPrimary,
                visualSize = 38.dp,
                iconSize = 18.dp,
                cornerRadius = 11.dp,
                modifier = Modifier.weight(1f)
            )
            NeumorphicIconButton(
                onClick = {
                    if (!isConnected) return@NeumorphicIconButton
                    coroutineScope.launch {
                        if (isRecording) {
                            val res = session.stopRecording()
                            res.onSuccess { file ->
                                Toast.makeText(context, "Gravação salva: ${file.name}", Toast.LENGTH_LONG).show()
                            }.onFailure { err ->
                                Toast.makeText(context, "Falha ao finalizar: ${err.message}", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            val file = recordingRepository.createVideoFile(deviceTitle)
                            val res = session.startRecording(file)
                            res.onSuccess {
                                Toast.makeText(context, "Gravando o stream… toque no botão novamente para PARAR", Toast.LENGTH_LONG).show()
                            }.onFailure { err ->
                                Toast.makeText(context, "Falha ao gravar: ${err.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                enabled = isConnected,
                icon = if (isRecording) Icons.Default.Stop else Icons.Default.Videocam,
                contentDescription = if (isRecording) "Parar gravação" else "Gravar vídeo (stream)",
                isActive = isRecording,
                activeColor = NeuAccentCoral,
                tint = NeuAccentCoral,
                visualSize = 38.dp,
                iconSize = 18.dp,
                cornerRadius = 11.dp,
                modifier = Modifier.weight(1f)
            )
        }

        // 7b. Desbloqueio/bloqueio remoto do ALVO + gravar o desbloqueio
        var showUnlockPin by remember { mutableStateOf(false) }
        var unlockPin by remember { mutableStateOf("") }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NeumorphicButton(
                onClick = { showUnlockPin = true },
                cornerRadius = 14.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Icon(Icons.Default.LockOpen, contentDescription = null, tint = NeuSuccess,
                    modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("DESBLOQUEAR", style = MaterialTheme.typography.labelSmall)
            }
            NeumorphicButton(
                onClick = { session.lockDevice() },
                cornerRadius = 14.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = NeuAccentCoral,
                    modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("BLOQUEAR", style = MaterialTheme.typography.labelSmall)
            }
            NeumorphicButton(
                onClick = {
                    if (isRecording) return@NeumorphicButton
                    coroutineScope.launch {
                        val file = recordingRepository.createVideoFile("$deviceTitle-desbloqueio")
                        session.recordUnlock(
                            unlockPin.takeIf { it.isNotBlank() },
                            file
                        ) { st -> Toast.makeText(context, st, Toast.LENGTH_SHORT).show() }
                            .onSuccess { f ->
                                Toast.makeText(context, "Desbloqueio gravado: ${f.name}", Toast.LENGTH_LONG).show()
                            }.onFailure { err ->
                                Toast.makeText(context, "Falha: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                    }
                },
                isOutlinedCoral = true,
                cornerRadius = 14.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Icon(Icons.Default.FiberManualRecord, contentDescription = null, tint = NeuAccentCoral,
                    modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("GRAVAR DESBLOQUEIO", style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }

        if (showUnlockPin) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showUnlockPin = false },
                title = { Text("Desbloquear o aparelho alvo") },
                text = {
                    Column {
                        Text(
                            "Acorda o aparelho, desliza o desbloqueio e digita o PIN " +
                                "remotamente. Deixe vazio se não há PIN.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(10.dp))
                        androidx.compose.material3.OutlinedTextField(
                            value = unlockPin,
                            onValueChange = { unlockPin = it.filter { c -> c.isDigit() }.take(12) },
                            label = { Text("PIN (opcional)") },
                            singleLine = true
                        )
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        showUnlockPin = false
                        session.unlockDevice(unlockPin.takeIf { it.isNotBlank() })
                    }) { Text("DESBLOQUEAR") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { showUnlockPin = false }) {
                        Text("Cancelar")
                    }
                }
            )
        }

        // 8. Ações principais INICIAR / PARAR
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NeumorphicButton(
                onClick = {
                    if (isConnected) {
                        session.controller?.resetVideo()
                    } else {
                        session.reconnect()
                    }
                },
                isOutlinedCoral = true,
                cornerRadius = 14.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("mirror_start_button")
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isConnected) "ATUALIZAR" else "INICIAR",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.5.sp
                )
            }

            NeumorphicButton(
                onClick = onDisconnect,
                cornerRadius = 14.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("mirror_stop_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Stop,
                    contentDescription = null,
                    tint = NeuTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "PARAR",
                    color = NeuTextSecondary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.5.sp
                )
            }
        }

        // 9. Rodapé de status
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .neumorphicSunken(cornerRadius = 10.dp, backgroundColor = NeuSurfaceSunken)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isViewOnly) {
                    "MODO VISUALIZAÇÃO – TOQUE DESATIVADO"
                } else {
                    "CONTROLE ATIVO – TOQUE, SEGURE OU DESLIZE NA TELA"
                },
                color = NeuTextSecondary,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        }
    }

    // Overlay: gerenciador de ficheiros do dispositivo alvo (só com sessão ativa)
    if (showFileManager && session.adbManager.isConnected) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NeuBackground)
        ) {
            FileManagerScreen(
                adbManager = session.adbManager,
                deviceName = deviceTitle,
                onClose = { showFileManager = false }
            )
        }
    }
}

@Composable
private fun ControlLabeledRow(
    label: String,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            color = NeuTextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp,
            modifier = Modifier.width(42.dp)
        )
        content()
    }
}

/** Como o vídeo se ajusta ao viewport do controlador. */
private enum class VideoScaleMode { FIT, FILL, STRETCH }

/** Zoom manual (pinça) + deslocamento, aplicados sobre o modo de escala. */
private data class VideoTransform(
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f
)

