package com.revivelink.host

import java.net.InetSocketAddress
import java.net.Socket

/**
 * Núcleo puro do cliente do AdbStraker Relay — SEM dependências Android.
 * Conecta por wss, registra o aparelho, pareia com um controlador e faz o
 * pipe do adbd local na porta [adbPort], com reconexão e backoff. Estados
 * e problemas saem por callbacks (status/adb_error) — o RelayClient
 * (Android) apenas cola isso ao Context/BuildConfig. Testável em JVM real
 * contra um relé de verdade (RelayCoreIntegrationTest).
 */
class RelayCore(
    val deviceId: String,
    val name: String,
    private val baseUrl: String,
    private val token: String,
    private val adbPort: Int = 5555,
    private val onStatusChange: (String) -> Unit = {},
    private val onAdbPortState: (Boolean) -> Unit = {}
) {
    private val lock = Any()
    private var ws: WsClient? = null
    private var pipe: Socket? = null
    @Volatile
    var running: Boolean = false
        private set
    private var runner: Thread? = null
    @Volatile
    private var adbReported: Boolean? = null

    fun start() {
        if (running) return
        running = true
        onStatusChange("conectando")
        runner = Thread(null, { loop() }, "RelayCore").apply { start() }
    }

    fun stop() {
        running = false
        runner?.interrupt()
        closeAll()
        onStatusChange("parado")
    }

    private fun closeAll() {
        synchronized(lock) {
            try { pipe?.close() } catch (_: Throwable) {}
            pipe = null
            try { ws?.close() } catch (_: Throwable) {}
            ws = null
        }
    }

    /** Sonda rápida: o adbd está ouvindo? */
    fun probeAdb(): Boolean = try {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", adbPort), 800); true }
    } catch (_: Throwable) {
        false
    }

    private fun sendStatus(client: WsClient, adbOk: Boolean) {
        if (adbReported == adbOk) return
        adbReported = adbOk
        onAdbPortState(adbOk)
        try {
            client.sendText("{\"type\":\"status\",\"adb5555\":$adbOk}")
        } catch (_: Throwable) {}
    }

    private fun reportAdbError(client: WsClient, msg: String) {
        try {
            client.sendText("{\"type\":\"adb_error\",\"msg\":\"${msg.replace("\"", "'")}\"}")
        } catch (_: Throwable) {}
    }

    private fun loop() {
        if (baseUrl.isBlank() || token.isBlank()) {
            onStatusChange("sem configuração")
            return
        }
        var backoffMs = 3_000L
        while (running) {
            try {
                val client = WsClient(RelayUrls.helperUrl(baseUrl, deviceId, name, token))
                synchronized(lock) { ws = client }
                client.connect(20_000)
                onStatusChange("conectado ao relé")
                backoffMs = 3_000L

                adbReported = null
                sendStatus(client, probeAdb())

                // keepalive: ping a cada 15 s (o relé também faz heartbeat)
                val pingThread = Thread(null, {
                    while (running) {
                        try {
                            Thread.sleep(15_000)
                            client.sendPing()
                        } catch (_: Throwable) {
                            try { client.close() } catch (_: Throwable) {}
                            break
                        }
                    }
                }, "RelayCore-ping").apply {
                    isDaemon = true
                    start()
                }

                while (running) {
                    val (opcode, data) = client.readMessage()
                    if (opcode == WsFrame.OP_TEXT) {
                        val text = String(data, Charsets.UTF_8)
                        when {
                            text.contains("\"controller_connected\"") -> {
                                if (probeAdb()) {
                                    try {
                                        val s = Socket("127.0.0.1", adbPort)
                                        s.tcpNoDelay = true
                                        synchronized(lock) {
                                            pipe?.close()
                                            pipe = s
                                        }
                                        startPipeWriter(s, client)
                                        onStatusChange("controlador pareado")
                                    } catch (e: Exception) {
                                        reportAdbError(
                                            client,
                                            "adbd deixou de responder em 127.0.0.1:$adbPort (${e.message})"
                                        )
                                        onStatusChange("ADB $adbPort indisponível")
                                    }
                                } else {
                                    reportAdbError(
                                        client,
                                        "A porta ADB ($adbPort) não está ativa neste aparelho. " +
                                            "Reative via USB/Wi-Fi com o switch «Ativar porta 5555»."
                                    )
                                    onStatusChange("ADB $adbPort indisponível")
                                }
                            }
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
                pingThread.interrupt()
            } catch (e: InterruptedException) {
                break
            } catch (e: Exception) {
                onStatusChange("reconectando (${backoffMs / 1000}s)")
            }
            closeAll()
            if (!running) break
            try { Thread.sleep(backoffMs) } catch (_: InterruptedException) { break }
            backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
        }
    }

    /** Direção alvo→controlador: bytes do adbd local → relé. */
    private fun startPipeWriter(pipeSocket: Socket, client: WsClient) {
        Thread(null, {
            val input = try {
                pipeSocket.getInputStream()
            } catch (_: Throwable) {
                return@Thread
            }
            val buf = ByteArray(8 * 1024)
            try {
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n > 0) client.sendBinary(buf.copyOf(n))
                }
            } catch (_: Throwable) {}
        }, "RelayCore-pipe").apply {
            isDaemon = true
            start()
        }
    }
}
