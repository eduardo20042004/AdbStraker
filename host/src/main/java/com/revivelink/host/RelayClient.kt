package com.revivelink.host

import android.content.Context
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Socket

/**
 * Cliente do AdbStraker Relay (VPS InstaBox): conecta por wss, registra este
 * aparelho (ANDROID_ID) e, quando um controlador pareia, abre um pipe com o
 * adbd local em 127.0.0.1:5555 transportando o protocolo ADB byte a byte.
 * Reconecta com backoff exponencial (3 s → 30 s).
 *
 * Nota: o pipe exige o adbd ouvindo na porta 5555 — ativada pelo controlador
 * via USB/Wi-Fi («Ativar porta 5555») até o próximo reinício do aparelho.
 */
class RelayClient(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private var job: Job? = null
    private var ws: WsClient? = null
    private var pipe: Socket? = null
    private val lock = Any()
    @Volatile
    private var running = false

    fun start() {
        if (running) return
        running = true
        job = scope.launch { loop() }
        Log.i(TAG, "RelayClient iniciado")
    }

    fun stop() {
        running = false
        job?.cancel()
        closeAll()
        Log.i(TAG, "RelayClient parado")
    }

    private fun closeAll() {
        synchronized(lock) {
            try {
                pipe?.close()
            } catch (_: Throwable) {}
            pipe = null
            try {
                ws?.close()
            } catch (_: Throwable) {}
            ws = null
        }
    }

    private suspend fun loop() {
        val base = BuildConfig.VPS_RELAY_URL
        val token = BuildConfig.VPS_RELAY_TOKEN
        if (base.isBlank()) {
            Log.w(TAG, "RelayClient sem VPS_RELAY_URL configurada")
            return
        }
        val deviceId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "desconhecido"
        val name = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        var backoffMs = 3_000L

        while (running) {
            try {
                val client = WsClient(
                    RelayUrls.helperUrl(base, deviceId, name, token)
                )
                synchronized(lock) { ws = client }
                client.connect(20_000)
                Log.i(TAG, "Relay: conectado como $deviceId ($name)")
                backoffMs = 3_000L

                while (running) {
                    val (opcode, data) = client.readMessage()
                    if (opcode == WsFrame.OP_TEXT) {
                        val text = String(data, Charsets.UTF_8)
                        when {
                            text.contains("\"controller_connected\"") -> {
                                try {
                                    val s = Socket("127.0.0.1", 5555)
                                    s.tcpNoDelay = true
                                    synchronized(lock) {
                                        pipe?.close()
                                        pipe = s
                                    }
                                    startPipeWriter(s, client)
                                    Log.i(TAG, "Relay: controlador pareado; pipe com adbd aberto")
                                } catch (e: Exception) {
                                    Log.w(
                                        TAG,
                                        "Relay: adbd não está em 127.0.0.1:5555 (${e.message}). " +
                                            "Ative a porta 5555 via USB/Wi-Fi."
                                    )
                                }
                            }
                            else -> Log.d(TAG, "Relay: $text")
                        }
                    } else {
                        val p = synchronized(lock) { pipe }
                        if (p != null && !p.isClosed) {
                            try {
                                p.getOutputStream().write(data)
                                p.getOutputStream().flush()
                            } catch (_: Throwable) {}
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Relay: conexão caiu (${e.message}); nova tentativa em ${backoffMs / 1000}s")
            }
            closeAll()
            if (!running) break
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
        }
    }

    /** Direção alvo→controlador: bytes do adbd local → relé. */
    private fun startPipeWriter(pipeSocket: Socket, client: WsClient) {
        scope.launch {
            val input = try {
                pipeSocket.getInputStream()
            } catch (_: Throwable) {
                return@launch
            }
            val buf = ByteArray(8 * 1024)
            try {
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n > 0) client.sendBinary(buf.copyOf(n))
                }
            } catch (_: Throwable) {}
        }
    }

    companion object {
        private const val TAG = "RelayClient"
    }
}
