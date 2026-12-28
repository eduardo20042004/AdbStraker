package com.revivelink.host

import java.net.InetSocketAddress
import java.net.Socket

/** Dados de estado do aparelho para as ops remotas (implementado pelo
 *  RelayClient com APIs Android; nos testes JVM, por um fake). */
interface OpsProvider {
    fun deviceInfo(): Map<String, String>
    fun battery(): Map<String, String>
}

/**
 * Núcleo puro do cliente do AdbStraker Relay — SEM dependências Android.
 * Conecta por wss, VERIFICA A PROVA ed25519 DO SERVIDOR (server_proof, mecanismo
 * de key pinning do RustDesk), registra o aparelho, mantém PRESENÇA com
 * heartbeat {"type":"hb"} a cada 15 s (RustDesk REG_INTERVAL), pareia com um
 * controlador e faz o pipe do adbd local na porta [adbPort], com reconexão e
 * backoff. Frames binários que começam com '{' (quando o pipe não está aberto)
 * são ops de estado JSON respondidas por texto. Estados e problemas saem por
 * callbacks (status/adb_error) — o RelayClient (Android) apenas cola isso ao
 * Context/BuildConfig. Testável em JVM real contra um relé de verdade
 * (RelayCoreIntegrationTest).
 */
class RelayCore(
    val deviceId: String,
    val name: String,
    private val baseUrl: String,
    private val token: String,
    private val relayPubKeyB64: String = "",
    private val adbPort: Int = 5555,
    private val opsProvider: OpsProvider? = null,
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

    /** Escapa texto para JSON simples (valores controlados pelo aparelho). */
    private fun jesc(v: String): String = v.replace("\\", "\\\\")
        .replace("\"", "\\\"").replace("\n", " ").replace("\r", " ")

    /**
     * Ops de estado (frames binários começando com '{' quando o pipe ADB não
     * está aberto) — resposta sempre por TEXTO. Nada de dados pessoais: só
     * ping/estado do aparelho/bateria. Entrada remota e espelhamento continuam
     * exigindo a porta 5555 (canal ADB).
     */
    private fun handleOp(client: WsClient, raw: ByteArray) {
        val op = try {
            val s = String(raw, Charsets.UTF_8).trim()
            Regex("\"op\"\\s*:\\s*\"([a-z_]+)\"").find(s)?.groupValues?.get(1) ?: ""
        } catch (_: Throwable) {
            ""
        }
        val body = when (op) {
            "ping" -> "\"ok\":true,\"ts\":${System.currentTimeMillis()}"
            "deviceinfo" -> opsProvider?.deviceInfo()?.let {
                "\"ok\":true,\"info\":{" + it.entries.joinToString(",") {
                        (k, v) -> "\"${jesc(k)}\":\"${jesc(v)}\""
                } + "}"
            } ?: "\"ok\":false,\"error\":\"sem provedor de estado\""
            "battery" -> opsProvider?.battery()?.let {
                "\"ok\":true,\"battery\":{" + it.entries.joinToString(",") {
                        (k, v) -> "\"${jesc(k)}\":\"${jesc(v)}\""
                } + "}"
            } ?: "\"ok\":false,\"error\":\"sem provedor de estado\""
            else -> "\"ok\":false,\"error\":\"op desconhecida: ${jesc(op.ifBlank { "?" })}\""
        }
        try {
            client.sendText("{\"type\":\"op_result\",\"op\":\"${jesc(op.ifBlank { "?" })}\",$body}")
        } catch (_: Throwable) {}
    }

    /**
     * Lê o PRIMEIRO frame após o handshake e EXIGE o server_proof ed25519 do
     * relé (assinatura sobre a Sec-WebSocket-Key DESTE cliente — mecanismo de
     * key pinning do RustDesk). Relé falso, MITM ou relé sem a chave privada
     * certa = conexão recusada (o loop reconecta com espera longa).
     */
    private fun verifyServerProof(client: WsClient): Boolean {
        if (relayPubKeyB64.isBlank()) return true
        return try {
            val (op, data) = client.readMessage()
            if (op != WsFrame.OP_TEXT) {
                onStatusChange("relé sem prova ed25519 — recusado")
                return false
            }
            val text = String(data, Charsets.UTF_8)
            val sig = Regex("\"sig\"\\s*:\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1)
            val ok = text.contains("server_proof") && sig != null &&
                Ed25519.verifyServerProof(relayPubKeyB64, client.lastWsKey, sig)
            if (!ok) {
                onStatusChange("relé não autêntico — prova ed25519 falhou")
            }
            ok
        } catch (_: Throwable) {
            onStatusChange("relé não autêntico — sem prova válida")
            false
        }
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

                if (!verifyServerProof(client)) {
                    onStatusChange("relé não autêntico — prova ed25519 falhou")
                    // não martelar contra um relé estranho: espera longa
                    closeAll()
                    if (!running) break
                    try { Thread.sleep(60_000) } catch (_: InterruptedException) { break }
                    continue
                }
                onStatusChange("relé verificado (ed25519)")
                backoffMs = 3_000L

                adbReported = null
                sendStatus(client, probeAdb())

                // presença + keepalive: {"type":"hb"} e PING a cada 15 s
                // (RustDesk: REG_INTERVAL=15s; servidor considera offline após 30s)
                val pingThread = Thread(null, {
                    while (running) {
                        try {
                            Thread.sleep(15_000)
                            client.sendPing()
                            client.sendText("{\"type\":\"hb\"}")
                        } catch (_: Throwable) {
                            try { client.close() } catch (_: Throwable) {}
                            break
                        }
                    }
                }, "RelayCore-presence").apply {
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
                        } else if (data.isNotEmpty() && data[0] == '{'.code.toByte()) {
                            // pipe não aberto (porta ADB morta): ops de estado JSON
                            handleOp(client, data)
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
