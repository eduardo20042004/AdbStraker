package com.revivelink.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import com.revivelink.scrcpy.SessionState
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
    var isPhysicalScreenOff by remember(deviceId) { mutableStateOf(initialScreenOff) }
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NeuBackground)
            .windowInsetsPadding(
                WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top)
            )
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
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

        // 4. Viewport de vídeo
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .neumorphicSunken(cornerRadius = 18.dp, backgroundColor = NeuSurfaceSunken)
                .border(1.dp, NeuBorderSoft, RoundedCornerShape(18.dp))
                .padding(8.dp),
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

                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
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

                            setOnTouchListener { v, event ->
                                if (isViewOnly) return@setOnTouchListener false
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
        }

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
        }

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

        // 7. Barra rápida de TECLAS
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
                icon = Icons.Default.FiberManualRecord,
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
                    if (!isConnected || isRecording) return@NeumorphicIconButton
                    val duration = sharedPrefs.getInt("default_record_seconds", 30)
                    coroutineScope.launch {
                        val file = recordingRepository.createVideoFile(deviceTitle)
                        Toast.makeText(context, "Gravando ${duration}s…", Toast.LENGTH_SHORT).show()
                        val res = session.recordScreen(duration, file)
                        res.onSuccess {
                            Toast.makeText(context, "Salvo em Vídeos e Capturas", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            Toast.makeText(context, "Falha ao gravar: ${err.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = isConnected && !isRecording,
                icon = Icons.Default.Videocam,
                contentDescription = "Gravar vídeo e baixar",
                isActive = isRecording,
                activeColor = NeuAccentCoral,
                tint = NeuAccentCoral,
                visualSize = 38.dp,
                iconSize = 18.dp,
                cornerRadius = 11.dp,
                modifier = Modifier.weight(1f)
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
