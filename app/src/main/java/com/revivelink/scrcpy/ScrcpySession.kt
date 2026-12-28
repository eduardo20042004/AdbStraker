package com.revivelink.scrcpy

import android.content.Context
import android.util.Log
import android.view.Surface
import com.revivelink.adb.AdbManager
import com.revivelink.control.ScrcpyController
import com.revivelink.data.AppLogBuffer
import com.revivelink.service.MirroringService
import com.revivelink.video.CoordinateTransformer
import com.revivelink.video.H264Recorder
import com.revivelink.video.VideoDecoder
import dadb.AdbStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.min

sealed class SessionState {
    object Idle : SessionState()
    data class Connecting(val step: String) : SessionState()
    data class Connected(val deviceName: String, val width: Int, val height: Int) : SessionState()
    data class Error(val message: String) : SessionState()
}

class ScrcpySession(
    private val context: Context,
    private val coroutineScope: CoroutineScope
) {
    companion object {
        private const val TAG = "ScrcpySession"
        private const val MAX_AUTO_RECONNECT_ATTEMPTS = 5
    }

    val adbManager = AdbManager(context)
    val usbAdbManager = com.revivelink.usb.UsbAdbManager(context)
    val coordinateTransformer = CoordinateTransformer()

    private val _state = MutableStateFlow<SessionState>(SessionState.Idle)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _fps = MutableStateFlow(0)
    val fps: StateFlow<Int> = _fps.asStateFlow()

    private val _droppedFrames = MutableStateFlow(0)
    val droppedFrames: StateFlow<Int> = _droppedFrames.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingStatus = MutableStateFlow<String?>(null)
    val recordingStatus: StateFlow<String?> = _recordingStatus.asStateFlow()

    private val _currentMaxSize = MutableStateFlow(1280)
    val currentMaxSize: StateFlow<Int> = _currentMaxSize.asStateFlow()

    private val _detectedWifiIp = MutableStateFlow<String?>(null)
    val detectedWifiIp: StateFlow<String?> = _detectedWifiIp.asStateFlow()

    var autoReconnectEnabled: Boolean = true
    var onWifiIpDetected: ((String) -> Unit)? = null

    var controller: ScrcpyController? = null
        private set

    var scrcpyVideoWidth: Int = 1080
        private set
    var scrcpyVideoHeight: Int = 2400
        private set

    private var videoDecoder: VideoDecoder? = null
    private var videoStream: AdbStream? = null
    private var controlStream: AdbStream? = null
    private var h264Recorder: H264Recorder? = null

    private var connectJob: Job? = null
    private var reconnectJob: Job? = null
    private var networkWatchJob: Job? = null
    private var reconnectAttempts = 0
    private var userRequestedDisconnect = false

    private var lastHost: String = AdbManager.DEFAULT_IP
    private var lastPort: Int = AdbManager.DEFAULT_PORT
    private var lastMaxSize: Int = 1280
    private var lastBitRate: Int = 8_000_000
    private var lastMaxFps: Int = 30
    private var lastIsUsb: Boolean = false
    var currentSurface: Surface? = null
        private set

    private var sessionWakeLock: android.os.PowerManager.WakeLock? = null
    private var sessionWifiLock: android.net.wifi.WifiManager.WifiLock? = null
    private var clipboardListener: android.content.ClipboardManager.OnPrimaryClipChangedListener? = null
    private var lastSyncedClipboard: String = ""

    private fun acquireLocks() {
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            sessionWakeLock = pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "AdbStraker:SessionWakeLock")?.apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
        } catch (_: Throwable) {}

        try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            @Suppress("DEPRECATION")
            sessionWifiLock = wm?.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "AdbStraker:SessionWifiLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Throwable) {}
    }

    private fun releaseLocks() {
        try {
            if (sessionWakeLock?.isHeld == true) sessionWakeLock?.release()
        } catch (_: Throwable) {}
        sessionWakeLock = null

        try {
            if (sessionWifiLock?.isHeld == true) sessionWifiLock?.release()
        } catch (_: Throwable) {}
        sessionWifiLock = null
    }

    private fun startNetworkRecoveryWatcher() {
        networkWatchJob?.cancel()
        networkWatchJob = coroutineScope.launch {
            var wasUnavailable = false
            MirroringService.networkAvailable.collect { available ->
                if (!available) {
                    wasUnavailable = true
                } else if (wasUnavailable && !userRequestedDisconnect && !lastIsUsb) {
                    wasUnavailable = false
                    if (_state.value is SessionState.Error && autoReconnectEnabled) {
                        val surf = currentSurface
                        if (surf != null && surf.isValid) {
                            AppLogBuffer.add(TAG, "Rede restaurada — tentando reconectar")
                            reconnectAttempts = 0
                            reconnect(surf)
                        }
                    }
                }
            }
        }
    }

    private fun isNetworkUnreachable(e: Throwable): Boolean {
        val msg = (e.message ?: "") + " " + (e.cause?.message ?: "")
        val markers = listOf(
            "ENETUNREACH", "Network is unreachable", "EHOSTUNREACH",
            "Host unreachable", "ENETDOWN", "Network is down", "ECONNREFUSED"
        )
        return markers.any { msg.contains(it, ignoreCase = true) }
    }

    private fun friendlyConnectionError(e: Throwable): String {
        val raw = e.message ?: ""
        return when {
            raw.contains("Connection refused", ignoreCase = true) ->
                "Conexão recusada: a Depuração sem fio está ativa em $lastHost:$lastPort?"
            raw.contains("device unauthorized", ignoreCase = true) || raw.contains("auth", ignoreCase = true) ->
                "Dispositivo não autorizado: toque em 'Permitir' na tela do aparelho alvo."
            raw.contains("timeout", ignoreCase = true) || raw.contains("timed out", ignoreCase = true) ->
                "Tempo esgotado: o aparelho alvo não respondeu em $lastHost:$lastPort (verifique a rede)."
            isNetworkUnreachable(e) ->
                "Rede indisponível: o aparelho alvo não está alcançável (Wi-Fi caiu, hotspot mudou ou o celular saiu da rede). Verifique a conexão de ambos e toque em INICIAR."
            else -> raw.ifBlank { "Erro desconhecido de conexão" }
        }
    }

    fun connect(
        host: String,
        port: Int = AdbManager.DEFAULT_PORT,
        surface: Surface,
        maxSize: Int = 1280,
        bitRate: Int = 8_000_000,
        maxFps: Int = 30
    ) {
        userRequestedDisconnect = false
        reconnectAttempts = 0
        lastHost = host
        lastPort = port
        lastMaxSize = maxSize
        _currentMaxSize.value = maxSize
        lastBitRate = bitRate
        lastMaxFps = maxFps
        lastIsUsb = false
        currentSurface = surface

        acquireLocks()
        startNetworkRecoveryWatcher()
        reconnectJob?.cancel()
        connectJob?.cancel()
        connectJob = coroutineScope.launch {
            try {
                disconnectInternal()
                connectInternal(host, port, surface, maxSize, bitRate, maxFps)
                reconnectAttempts = 0
            } catch (e: Throwable) {
                if (!isActive || userRequestedDisconnect) return@launch
                Log.e(TAG, "Connection failed", e)
                val msg = friendlyConnectionError(e)
                AppLogBuffer.add(TAG, msg, isError = true)
                _state.value = SessionState.Error(msg)
                if (autoReconnectEnabled && isNetworkUnreachable(e)) {
                    scheduleAutoReconnect()
                }
                disconnectInternal(clearError = false)
            }
        }
    }

    fun connectUsb(
        surface: Surface,
        maxSize: Int = 1280,
        bitRate: Int = 8_000_000,
        maxFps: Int = 30
    ) {
        userRequestedDisconnect = false
        reconnectAttempts = 0
        lastMaxSize = maxSize
        _currentMaxSize.value = maxSize
        lastBitRate = bitRate
        lastMaxFps = maxFps
        lastIsUsb = true
        currentSurface = surface

        acquireLocks()
        reconnectJob?.cancel()
        connectJob?.cancel()
        connectJob = coroutineScope.launch {
            try {
                disconnectInternal()
                _state.value = SessionState.Connecting("Detectando dispositivo USB ADB...")
                val usbDev = usbAdbManager.findConnectedAdbDevice()
                    ?: throw IllegalStateException("Nenhum dispositivo USB com ADB encontrado. Conecte via cabo Tipo-C e ative a Depuração USB.")

                _state.value = SessionState.Connecting("Iniciando ponte USB...")
                val bridge = usbAdbManager.startBridge(usbDev, coroutineScope)

                connectInternal("127.0.0.1", bridge.port, surface, maxSize, bitRate, maxFps)
                reconnectAttempts = 0

                // Lê silenciosamente o IP Wi-Fi do dispositivo sem reiniciar adbd (mantém o espelhamento USB ativo)
                launch(Dispatchers.IO) {
                    val ip = adbManager.getWifiIpAddress()
                    if (!ip.isNullOrBlank()) {
                        _detectedWifiIp.value = ip
                        onWifiIpDetected?.invoke(ip)
                    }
                }
            } catch (e: Throwable) {
                if (!isActive || userRequestedDisconnect) return@launch
                Log.e(TAG, "USB Connection failed", e)
                val msg = when {
                    e.message?.contains("device unauthorized") == true || e.message?.contains("auth") == true ->
                        "Dispositivo não autorizado: toque em 'Permitir' na tela do aparelho alvo."
                    else -> e.message ?: "Erro de conexão USB"
                }
                AppLogBuffer.add(TAG, msg, isError = true)
                _state.value = SessionState.Error(msg)
                disconnectInternal(clearError = false)
            }
        }
    }

    /**
     * Ativa ADB TCP/IP na porta indicada enquanto conectado via USB, salva o IP Wi-Fi detectado
     * e encerra a sessão USB com segurança (reiniciar adbd derruba o túnel USB).
     */
    suspend fun configureWirelessAndDisconnect(port: Int = AdbManager.DEFAULT_PORT): Result<String> {
        val result = adbManager.enableTcpIpMode(port)
        result.onSuccess { ip ->
            if (ip.isNotBlank()) {
                _detectedWifiIp.value = ip
                onWifiIpDetected?.invoke(ip)
            }
        }
        disconnect()
        return result
    }

    /**
     * Altera dinamicamente a resolução máxima (720 / 1280 / 1920px).
     * Como o scrcpy aplica max_size ao iniciar o servidor, o stream é reiniciado suavemente.
     */
    fun switchMaxSize(newMaxSize: Int) {
        val safeSize = newMaxSize.coerceIn(480, 2160)
        if (safeSize == lastMaxSize && isSessionAlive()) return
        lastMaxSize = safeSize
        _currentMaxSize.value = safeSize
        lastBitRate = when {
            safeSize <= 720 -> 4_000_000
            safeSize <= 1280 -> 6_000_000
            else -> 8_000_000
        }
        AppLogBuffer.add(TAG, "Alterando limite de resolução para ${safeSize}px máx.")
        val surf = currentSurface ?: return
        if (surf.isValid) {
            reconnect(surf)
        }
    }

    fun reconnect(newSurface: Surface? = null) {
        val targetSurface = newSurface ?: currentSurface
        if (targetSurface == null || !targetSurface.isValid) {
            Log.w(TAG, "Cannot reconnect: Surface is null or invalid")
            return
        }
        if (lastIsUsb) {
            connectUsb(
                surface = targetSurface,
                maxSize = lastMaxSize,
                bitRate = lastBitRate,
                maxFps = lastMaxFps
            )
        } else {
            connect(
                host = lastHost,
                port = lastPort,
                surface = targetSurface,
                maxSize = lastMaxSize,
                bitRate = lastBitRate,
                maxFps = lastMaxFps
            )
        }
    }

    private fun scheduleAutoReconnect() {
        if (!autoReconnectEnabled || userRequestedDisconnect) return
        if (reconnectAttempts >= MAX_AUTO_RECONNECT_ATTEMPTS) {
            AppLogBuffer.add(TAG, "Limite máximo de tentativas de reconexão atingido", isError = true)
            return
        }
        val surf = currentSurface ?: return
        if (!surf.isValid) return

        reconnectJob?.cancel()
        val attempt = ++reconnectAttempts
        val backoffMs = min(10_000L, 1000L * (1L shl (attempt - 1)))
        AppLogBuffer.add(TAG, "Agendando reconexão #$attempt em ${backoffMs / 1000.0}s")
        reconnectJob = coroutineScope.launch {
            delay(backoffMs)
            if (!userRequestedDisconnect && _state.value is SessionState.Error) {
                val activeSurf = currentSurface
                if (activeSurf != null && activeSurf.isValid) {
                    reconnect(activeSurf)
                }
            }
        }
    }

    private suspend fun connectInternal(
        host: String,
        port: Int,
        surface: Surface,
        maxSize: Int,
        bitRate: Int,
        maxFps: Int
    ) {
        _state.value = SessionState.Connecting("Conectando ao dispositivo via ADB ($host:$port)...")
        adbManager.connect(host, port)

        _state.value = SessionState.Connecting("Enviando scrcpy-server...")
        adbManager.pushServerAsset()

        _state.value = SessionState.Connecting("Iniciando scrcpy-server (${maxSize}px)...")
        adbManager.startServer(
            maxSize = maxSize,
            bitRate = bitRate,
            maxFps = maxFps
        )

        _state.value = SessionState.Connecting("Estabelecendo túnel de vídeo...")
        var vStream: AdbStream? = null
        var attempts = 0
        val maxAttempts = 120
        while (vStream == null && attempts < maxAttempts) {
            try {
                delay(80)
                vStream = adbManager.openSocket()
            } catch (e: Exception) {
                attempts++
                Log.d(TAG, "Waiting for scrcpy video socket... attempt $attempts/$maxAttempts")
            }
        }

        if (vStream == null) {
            throw IllegalStateException("Falha ao abrir socket de vídeo do scrcpy após $maxAttempts tentativas")
        }
        videoStream = vStream

        _state.value = SessionState.Connecting("Estabelecendo túnel de controle...")
        var cStream: AdbStream? = null
        var cAttempts = 0
        val maxControlAttempts = 60
        while (cStream == null && cAttempts < maxControlAttempts) {
            try {
                delay(60)
                cStream = adbManager.openSocket()
            } catch (e: Exception) {
                cAttempts++
            }
        }
        if (cStream == null) {
            throw IllegalStateException("Falha ao abrir socket de controle do scrcpy após $maxControlAttempts tentativas")
        }
        controlStream = cStream

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val ctrl = ScrcpyController(cStream, coroutineScope)

        ctrl.onClipboardReceived = { text ->
            try {
                if (text != lastSyncedClipboard) {
                    lastSyncedClipboard = text
                    val clip = android.content.ClipData.newPlainText("AdbStraker", text)
                    clipboard.setPrimaryClip(clip)
                }
            } catch (_: Exception) {}
        }
        controller = ctrl

        clipboardListener = android.content.ClipboardManager.OnPrimaryClipChangedListener {
            try {
                val clipData = clipboard.primaryClip
                if (clipData != null && clipData.itemCount > 0) {
                    val text = clipData.getItemAt(0).text?.toString() ?: ""
                    if (text.isNotEmpty() && text != lastSyncedClipboard) {
                        lastSyncedClipboard = text
                        controller?.setClipboard(text, paste = false)
                    }
                }
            } catch (_: Exception) {}
        }
        clipboard.addPrimaryClipChangedListener(clipboardListener)

        _state.value = SessionState.Connecting("Inicializando decodificador de baixa latência...")
        val decoder = VideoDecoder(
            videoStream = vStream,
            surface = surface,
            coroutineScope = coroutineScope,
            onConfigured = { deviceName, width, height ->
                scrcpyVideoWidth = width
                scrcpyVideoHeight = height
                coordinateTransformer.updateDimensions(
                    videoW = width,
                    videoH = height,
                    containerW = coordinateTransformer.currentContainerWidth,
                    containerH = coordinateTransformer.currentContainerHeight
                )
                AppLogBuffer.add(TAG, "Stream pronto: $deviceName (${width}x${height})")
                _state.value = SessionState.Connected(deviceName, width, height)
            },
            onDimensionChanged = { width, height ->
                scrcpyVideoWidth = width
                scrcpyVideoHeight = height
                coordinateTransformer.updateDimensions(
                    videoW = width,
                    videoH = height,
                    containerW = coordinateTransformer.currentContainerWidth,
                    containerH = coordinateTransformer.currentContainerHeight
                )
                val currentState = _state.value
                if (currentState is SessionState.Connected) {
                    _state.value = currentState.copy(width = width, height = height)
                }
            },
            onFpsUpdate = { currentFps ->
                _fps.value = currentFps
            },
            onStatsUpdate = { _, dropped ->
                _droppedFrames.value = dropped
            },
            onError = { throwable ->
                if (!userRequestedDisconnect && (_state.value is SessionState.Connected || _state.value is SessionState.Connecting)) {
                    val msg = throwable.message ?: ""
                    if (!msg.contains("Released", ignoreCase = true) && !msg.contains("closed", ignoreCase = true)) {
                        AppLogBuffer.add(TAG, "Erro no stream: $msg", isError = true)
                        _state.value = SessionState.Error("Transmissão de vídeo interrompida: $msg")
                        scheduleAutoReconnect()
                    }
                }
            }
        )
        videoDecoder = decoder
        decoder.start()
    }

    /**
     * Inicia a gravação contínua do stream de vídeo no CONTROLADOR (MediaMuxer MP4).
     * Não usa `screenrecord` no alvo — evita o timeout de leitura do shell ADB que
     * derrubava a conexão inteira ("Falha ao gravar/baixar: null" + "Broken pipe").
     */
    fun startRecording(outputFile: File): Result<Unit> {
        val decoder = videoDecoder
        if (decoder == null || !isSessionAlive()) {
            return Result.failure(IllegalStateException("Conecte ao dispositivo antes de gravar"))
        }
        if (_isRecording.value) {
            return Result.failure(IllegalStateException("Já existe uma gravação em andamento"))
        }
        val mime = decoder.currentMimeType ?: android.media.MediaFormat.MIMETYPE_VIDEO_AVC
        val recorder = H264Recorder(outputFile, mime, scrcpyVideoWidth, scrcpyVideoHeight)
        return try {
            recorderInitialized(decoder, recorder)
            _isRecording.value = true
            _recordingStatus.value = "Gravando…"
            // Força quadros: stream parado (ecrã estático) = MP4 vazio. O
            // RESET_VIDEO pede um keyframe imediato ao servidor scrcpy e o
            // WAKEUP garante que há imagem para gravar.
            coroutineScope.launch(Dispatchers.IO) {
                try { controller?.sendWakeUp() } catch (_: Throwable) {}
                delay(120)
                try { controller?.resetVideo() } catch (_: Throwable) {}
            }
            AppLogBuffer.add(TAG, "Gravação iniciada (stream → ${outputFile.name})")
            Result.success(Unit)
        } catch (t: Throwable) {
            decoder.rawPacketSink = null
            h264Recorder = null
            AppLogBuffer.add(TAG, "Falha ao iniciar gravação: ${t.message}", isError = true)
            Result.failure(t)
        }
    }

    private fun recorderInitialized(decoder: VideoDecoder, recorder: H264Recorder) {
        h264Recorder = recorder
        decoder.rawPacketSink = { data, size, isConfig, isKeyFrame, ptsUs ->
            if (isConfig) {
                if (!recorder.isCapturing) {
                    try {
                        recorder.start(data.copyOf(size))
                    } catch (t: Throwable) {
                        AppLogBuffer.add(TAG, "Falha ao preparar muxer: ${t.message}", isError = true)
                    }
                }
            } else {
                recorder.writeSample(data, size, ptsUs, isKeyFrame)
            }
        }
    }

    /** Finaliza a gravação atual e devolve o ficheiro MP4 gerado. */
    suspend fun stopRecording(): Result<File> {
        val recorder = h264Recorder
            ?: return Result.failure(IllegalStateException("Nenhuma gravação em andamento"))
        val decoder = videoDecoder
        decoder?.rawPacketSink = null
        h264Recorder = null
        _isRecording.value = false
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val ok = try {
                recorder.finalizeAndValidate()
            } catch (t: Throwable) {
                AppLogBuffer.add(TAG, "Erro ao finalizar gravação: ${t.message}", isError = true)
                false
            }
            if (ok) {
                _recordingStatus.value = "Salvo: ${recorder.outputFile.name}"
                AppLogBuffer.add(TAG, "Gravação salva: ${recorder.outputFile.name} (${recorder.outputFile.length() / 1024} KB)")
                Result.success(recorder.outputFile)
            } else {
                try { recorder.outputFile.delete() } catch (_: Exception) {}
                _recordingStatus.value = "Gravação vazia"
                Result.failure(IllegalStateException("Nenhum quadro foi gravado (stream inativo?)"))
            }
        }
    }

    /**
     * Gravação temporizada compatível com o diálogo de ações: grava [durationSeconds]
     * usando o próprio stream H.264 recebido e finaliza automaticamente.
     */
    suspend fun recordScreen(
        durationSeconds: Int,
        outputFile: File,
        onStatus: (String) -> Unit = {}
    ): Result<File> {
        if (_isRecording.value) {
            return Result.failure(IllegalStateException("Já existe uma gravação em andamento"))
        }
        val safeDuration = durationSeconds.coerceIn(5, 600)
        _recordingStatus.value = "Preparando gravação de ${safeDuration}s…"
        val startRes = startRecording(outputFile)
        if (startRes.isFailure) {
            val err = startRes.exceptionOrNull() ?: IllegalStateException("Falha ao iniciar gravação")
            _recordingStatus.value = err.message
            onStatus(err.message ?: "Falha ao iniciar gravação")
            return Result.failure(err)
        }
        onStatus("Gravando ${safeDuration}s no stream…")
        delay(safeDuration * 1000L)
        return stopRecording()
    }

    /** Desbloqueio remoto do ALVO (acordar + deslizar + PIN opcional). */
    fun unlockDevice(pin: String? = null) {
        val ctl = controller ?: return
        _recordingStatus.value = null
        AppLogBuffer.add(TAG, "Desbloqueio remoto solicitado (pin=${if (pin.isNullOrBlank()) "não" else "sim"})")
        ctl.sendUnlockSequence(pin, scrcpyVideoWidth, scrcpyVideoHeight)
    }

    /** Bloqueio remoto do ALVO (visor off + power). */
    fun lockDevice() {
        val ctl = controller ?: return
        AppLogBuffer.add(TAG, "Bloqueio remoto solicitado")
        ctl.sendLockSequence()
    }

    /**
     * «Gravar o desbloqueio»: inicia a gravação do stream, força keyframe,
     * executa a sequência de desbloqueio e finaliza — o MP4 mostra o ecrã
     * acendendo e o desbloqueio acontecendo.
     */
    suspend fun recordUnlock(
        pin: String?,
        outputFile: File,
        onStatus: (String) -> Unit = {}
    ): Result<File> {
        if (_isRecording.value) {
            return Result.failure(IllegalStateException("Já existe uma gravação em andamento"))
        }
        val startRes = startRecording(outputFile)
        if (startRes.isFailure) {
            val err = startRes.exceptionOrNull() ?: IllegalStateException("Falha ao iniciar gravação")
            onStatus(err.message ?: "Falha ao iniciar gravação")
            return Result.failure(err)
        }
        onStatus("Gravando o desbloqueio…")
        delay(600) // espera o keyframe do reset_video
        unlockDevice(pin)
        delay(3500) // acorda + swipe + pin + settle
        // um último reset para garantir quadro final no MP4
        try { controller?.resetVideo() } catch (_: Throwable) {}
        delay(800)
        val res = stopRecording()
        res.onSuccess { onStatus("Desbloqueio gravado: ${it.name}") }
        res.onFailure { onStatus(it.message ?: "Gravação do desbloqueio falhou") }
        return res
    }

    suspend fun captureScreenshot(outputFile: File): Result<File> {
        return adbManager.captureScreenshot(outputFile)
    }

    fun isSessionAlive(): Boolean {
        return _state.value is SessionState.Connected && videoStream != null && videoDecoder != null
    }

    fun setOutputSurface(surface: Surface) {
        currentSurface = surface
        videoDecoder?.setOutputSurface(surface)
    }

    fun onSurfaceRestored(surface: Surface) {
        currentSurface = surface
        if (!isSessionAlive()) {
            Log.d(TAG, "onSurfaceRestored: Session dropped while backgrounded, auto-reconnecting...")
            reconnect(surface)
            return
        }
        setOutputSurface(surface)
        coroutineScope.launch(Dispatchers.IO) {
            try {
                controller?.resetVideo()
                delay(100)
                controller?.sendWakeUp()
            } catch (_: Exception) {}
        }
    }

    fun notifySurfaceDestroyed() {
        videoDecoder?.notifySurfaceDestroyed()
    }

    fun disconnect(clearError: Boolean = true) {
        userRequestedDisconnect = true
        reconnectJob?.cancel()
        reconnectJob = null
        networkWatchJob?.cancel()
        networkWatchJob = null
        connectJob?.cancel()
        connectJob = null
        disconnectInternal(clearError)
    }

    private fun disconnectInternal(clearError: Boolean = true) {
        if (clearError || _state.value !is SessionState.Error) {
            _state.value = SessionState.Idle
        }
        _fps.value = 0
        _droppedFrames.value = 0

        // Abort any in-flight client-side recording when the session dies
        try {
            h264Recorder?.stop()
        } catch (_: Exception) {}
        h264Recorder = null
        _isRecording.value = false

        try {
            controller?.close()
        } catch (_: Exception) {}
        controller = null

        try {
            videoDecoder?.stop()
        } catch (_: Exception) {}
        videoDecoder = null

        try {
            videoStream?.close()
        } catch (_: Exception) {}
        videoStream = null

        try {
            controlStream?.close()
        } catch (_: Exception) {}
        controlStream = null

        clipboardListener?.let {
            try {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.removePrimaryClipChangedListener(it)
            } catch (_: Exception) {}
            clipboardListener = null
        }

        adbManager.disconnect()
        usbAdbManager.stopBridge()
        releaseLocks()
    }

    fun pushLocalClipboardToRemote() {
        val ctrl = controller ?: return
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clipData = clipboard.primaryClip
            if (clipData != null && clipData.itemCount > 0) {
                val text = clipData.getItemAt(0).text?.toString()
                if (!text.isNullOrEmpty() && text != lastSyncedClipboard) {
                    lastSyncedClipboard = text
                    ctrl.setClipboard(text, paste = false)
                }
            }
        } catch (_: Exception) {}
    }
}
