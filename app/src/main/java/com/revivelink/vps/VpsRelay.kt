package com.revivelink.vps

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.net.ssl.SSLSocketFactory

/**
 * Acesso à distância via VPS (InstaBox).
 *
 * Arquitetura: o Helper no aparelho alvo conecta-se por WebSocket ao
 * AdbStraker Relay rodando na máquina InstaBox; o controlador também conecta
 * ao relé e recebe um servidor local em 127.0.0.1:<porta> que transporta o
 * protocolo ADB byte a byte — o Dadb conecta nessa porta local como se fosse
 * o aparelho. Nada do fluxo ADB/scrcpy muda.
 */
object VpsRelay {
    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

    fun encodeQuery(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8)

    fun ctrlUrl(baseUrl: String, deviceId: String, token: String): String =
        "$baseUrl/?role=ctrl&device=${encodeQuery(deviceId)}&token=${encodeQuery(token)}"

    fun helperUrl(baseUrl: String, deviceId: String, name: String, token: String): String =
        "$baseUrl/?role=helper&device=${encodeQuery(deviceId)}&name=${encodeQuery(name)}&token=${encodeQuery(token)}"

    /** Valor esperado de Sec-WebSocket-Accept (RFC 6455 §4.2.2). */
    fun expectedAccept(wsKeyB64: String): String {
        val sha1 = MessageDigest.getInstance("SHA-1")
            .digest((wsKeyB64 + WS_GUID).toByteArray(Charsets.US_ASCII))
        return Base64.getEncoder().encodeToString(sha1)
    }

    fun sanitizeDeviceId(raw: String): String {
        val clean = raw.trim().lines().lastOrNull { it.isNotBlank() } ?: ""
        return clean.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(64)
    }
}

/** Frame WebSocket — codec puro (testável). */
object WsFrame {
    const val OP_CONT = 0x0
    const val OP_TEXT = 0x1
    const val OP_BINARY = 0x2
    const val OP_CLOSE = 0x8
    const val OP_PING = 0x9
    const val OP_PONG = 0xA

    data class Encoded(val header: ByteArray, val maskedPayload: ByteArray)

    /** Codifica um frame cliente (sempre mascarado quando maskKey != null). */
    fun encode(opcode: Int, payload: ByteArray, maskKey: ByteArray?): Encoded {
        val maskBit = if (maskKey != null) 0x80 else 0x00
        val lenHeader = when {
            payload.size < 126 -> byteArrayOf(payload.size.toByte())
            payload.size < 65536 -> byteArrayOf(
                126.toByte(),
                ((payload.size shr 8) and 0xFF).toByte(),
                (payload.size and 0xFF).toByte()
            )
            else -> byteArrayOf(
                127.toByte(),
                0, 0, 0, 0,
                ((payload.size shr 24) and 0xFF).toByte(),
                ((payload.size shr 16) and 0xFF).toByte(),
                ((payload.size shr 8) and 0xFF).toByte(),
                (payload.size and 0xFF).toByte()
            )
        }
        val header = ByteArray(lenHeader.size + 1)
        header[0] = (0x80 or opcode).toByte()
        lenHeader.copyInto(header, 1)
        if (maskKey != null) {
            header[1] = (header[1].toInt() or maskBit).toByte()
        }
        val masked = if (maskKey != null) {
            ByteArray(payload.size) { i -> (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte() }
        } else {
            payload
        }
        return Encoded(header, masked)
    }

    data class Decoded(val fin: Boolean, val opcode: Int, val payload: ByteArray)

    /** Decodifica um frame do início do buffer (puro — usado nos testes e pelo leitor). */
    fun decode(buf: ByteArray, offset: Int = 0): Pair<Decoded, Int>? {
        if (buf.size - offset < 2) return null
        val b0 = buf[offset].toInt() and 0xFF
        val b1 = buf[offset + 1].toInt() and 0xFF
        val fin = (b0 and 0x80) != 0
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        val len0 = b1 and 0x7F
        var idx = offset + 2
        val len = when {
            len0 < 126 -> len0
            len0 == 126 -> {
                if (buf.size - idx < 2) return null
                val v = ((buf[idx].toInt() and 0xFF) shl 8) or (buf[idx + 1].toInt() and 0xFF)
                idx += 2
                v
            }
            else -> {
                if (buf.size - idx < 8) return null
                var v = 0L
                for (i in 0 until 8) v = (v shl 8) or (buf[idx + i].toLong() and 0xFF)
                idx += 8
                v.toInt()
            }
        }
        val maskKey = if (masked) {
            if (buf.size - idx < 4) return null
            val k = buf.copyOfRange(idx, idx + 4)
            idx += 4
            k
        } else null
        if (buf.size - idx < len) return null
        val payload = buf.copyOfRange(idx, idx + len)
        val unmasked = if (maskKey != null) {
            ByteArray(len) { i -> (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte() }
        } else payload
        return Decoded(fin, opcode, unmasked) to (idx + len - offset)
    }
}

/** Mensagem recebida: opcode (texto/binário) + payload. */
data class WsMessage(val opcode: Int, val data: ByteArray)

/**
 * Cliente WebSocket mínimo (RFC 6455) sem dependências externas — suporta
 * texto, binário, ping/pong, close e continuação (fragmentação).
 * Único consumidor por conexão: chame [connect] e depois [readMessage] em loop.
 */
class WsClient(url: String) {

    private val uri = URI(url)
    private val useTls: Boolean = uri.scheme == "wss" || uri.scheme == "https"
    private val host: String = uri.host ?: throw IllegalArgumentException("URL sem host: $url")
    private val port: Int = if (uri.port > 0) uri.port else if (useTls) 443 else 80
    private val path: String = buildString {
        append(if (uri.path.isNullOrBlank()) "/" else uri.path)
        if (!uri.rawQuery.isNullOrBlank()) {
            append('?')
            append(uri.rawQuery)
        }
    }

    private var socket: Socket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    private val writeLock = Any()
    private val random = SecureRandom()

    /** Sec-WebSocket-Key enviada neste handshake (o relé assina sobre ela). */
    var lastWsKey: String = ""
        private set

    /** Bytes lidos além do fim do cabeçalho HTTP (ex.: server_proof no mesmo segmento). */
    private var leftover: ByteArray = ByteArray(0)

    @Volatile
    var isOpen: Boolean = false
        private set

    fun connect(timeoutMs: Int = 20_000) {
        val raw = if (useTls) SSLSocketFactory.getDefault().createSocket() else Socket()
        socket = raw
        raw.connect(InetSocketAddress(host, port), timeoutMs)
        raw.soTimeout = timeoutMs
        input = raw.getInputStream()
        output = raw.getOutputStream()
        handshake()
        // Pós-handshake: leitura sem timeout — vitalidade garantida por pings
        // do próprio cliente (15 s) e pelo heartbeat do relé.
        raw.soTimeout = 0
        isOpen = true
    }

    private fun handshake() {
        val keyBytes = ByteArray(16).also { random.nextBytes(it) }
        val wsKey = Base64.getEncoder().encodeToString(keyBytes)
        lastWsKey = wsKey
        val request = buildString {
            append("GET ").append(path).append(" HTTP/1.1\r\n")
            append("Host: ").append(host).append(":").append(port).append("\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: ").append(wsKey).append("\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("User-Agent: AdbStraker/2.5.0\r\n")
            append("\r\n")
        }
        output?.write(request.toByteArray(Charsets.US_ASCII))
        output?.flush()

        // Lê o cabeçalho de resposta e GUARDA bytes além de \r\n\r\n
        // (o relé v4 manda o server_proof logo depois do 101 — pode vir no
        //  mesmo segmento TCP e NÃO pode ser descartado)
        val headBuf = StringBuilder()
        val rawBuf = java.io.ByteArrayOutputStream()
        val block = ByteArray(1024)
        while (true) {
            val n = input?.read(block) ?: throw EOFException("ws: conexão fechada no handshake")
            if (n < 0) throw EOFException("ws: fim do stream no handshake")
            rawBuf.write(block, 0, n)
            for (i in 0 until n) headBuf.append(block[i].toInt().toChar())
            if (headBuf.indexOf("\r\n\r\n") >= 0) break
        }
        val raw = rawBuf.toByteArray()
        val marker = "\r\n\r\n".toByteArray(Charsets.US_ASCII)
        val headerEnd = indexOfBytes(raw, marker)
        if (headerEnd >= 0) {
            val after = headerEnd + marker.size
            if (raw.size > after) leftover = raw.copyOfRange(after, raw.size)
        }
        val head = headBuf.toString()
        val statusLine = head.lineSequence().firstOrNull()?.trim().orEmpty()
        if (!statusLine.contains("101")) {
            throw IllegalStateException("ws handshake falhou: $statusLine")
        }
        val accept = head.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("Sec-WebSocket-Accept:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()
            ?: throw IllegalStateException("ws handshake sem Sec-WebSocket-Accept")
        if (accept != VpsRelay.expectedAccept(wsKey)) {
            throw IllegalStateException("ws handshake: accept inválido")
        }
    }

    /** Envia payload binário (frame mascarado, cliente). */
    fun sendBinary(data: ByteArray) = sendFrame(WsFrame.OP_BINARY, data)

    fun sendText(text: String) = sendFrame(WsFrame.OP_TEXT, text.toByteArray(Charsets.UTF_8))

    fun sendPong(data: ByteArray) = sendFrame(WsFrame.OP_PONG, data)

    /** Ping de keepalive (mantém NATs vivos e detecta morte do TCP). */
    fun sendPing() = sendFrame(WsFrame.OP_PING, ByteArray(0))

    private fun sendFrame(opcode: Int, payload: ByteArray) {
        val maskKey = ByteArray(4).also { random.nextBytes(it) }
        val enc = WsFrame.encode(opcode, payload, maskKey)
        synchronized(writeLock) {
            val out = output ?: return
            out.write(enc.header)
            out.write(maskKey)
            out.write(enc.maskedPayload)
            out.flush()
        }
    }

    private fun indexOfBytes(data: ByteArray, pattern: ByteArray): Int {
        outer@ for (i in 0..(data.size - pattern.size).coerceAtLeast(0)) {
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun readExact(n: Int): ByteArray {
        // primeiro consome bytes que chegaram junto com o cabeçalho do handshake
        if (leftover.isNotEmpty()) {
            val take = leftover.size.coerceAtMost(n)
            val out = leftover.copyOfRange(0, take)
            leftover = if (take == leftover.size) ByteArray(0) else leftover.copyOfRange(take, leftover.size)
            if (out.size == n) return out
            return out + readExact(n - out.size)
        }
        val buf = ByteArray(n)
        var off = 0
        val stream = input
        while (off < n) {
            val r = stream?.read(buf, off, n - off) ?: throw EOFException("ws fechado")
            if (r < 0) throw EOFException("ws fechado")
            off += r
        }
        return buf
    }

    /** Lê a próxima mensagem de dados (texto/binário), tratando ping e fragmentação. */
    fun readMessage(): WsMessage {
        var acc = ByteArray(0)
        while (true) {
            val head = readExact(2)
            val b0 = head[0].toInt() and 0xFF
            val b1 = head[1].toInt() and 0xFF
            val opcode = b0 and 0x0F
            val len0 = b1 and 0x7F
            val len = when {
                len0 < 126 -> len0
                len0 == 126 -> {
                    val b = readExact(2)
                    ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF)
                }
                else -> {
                    val b = readExact(8)
                    var v = 0L
                    for (i in 0 until 8) v = (v shl 8) or (b[i].toLong() and 0xFF)
                    v.toInt()
                }
            }
            val payload = if (len > 0) readExact(len) else ByteArray(0)
            when (opcode) {
                WsFrame.OP_PING -> sendPong(payload)
                WsFrame.OP_PONG -> Unit
                WsFrame.OP_CLOSE -> {
                    try {
                        sendFrame(WsFrame.OP_CLOSE, payload.take(2).toByteArray())
                    } catch (_: Throwable) {}
                    isOpen = false
                    throw EOFException("ws fechado pelo servidor")
                }
                WsFrame.OP_CONT -> {
                    acc += payload
                    if ((b0 and 0x80) != 0) return WsMessage(WsFrame.OP_TEXT, acc)
                }
                else -> {
                    if ((b0 and 0x80) != 0) return WsMessage(opcode, payload)
                    acc = payload
                }
            }
        }
    }

    fun close() {
        isOpen = false
        try {
            sendFrame(WsFrame.OP_CLOSE, byteArrayOf((1000 shr 8).toByte(), (1000 and 0xFF).toByte()))
        } catch (_: Throwable) {}
        try {
            socket?.close()
        } catch (_: Throwable) {}
    }
}

/**
 * Ponte local para o relé: conecta por wss, aguarda o pareamento com o Helper
 * e expõe 127.0.0.1:<porta> que transporta o protocolo ADB byte a byte.
 */
class RelayBridge(
    val deviceId: String,
    val relayUrl: String,
    val token: String,
    private val onStatus: (String) -> Unit = {}
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var ws: WsClient? = null
    private var server: ServerSocket? = null
    private var activeClient: Socket? = null
    @Volatile
    var localPort: Int = 0
        private set
    @Volatile
    var isAlive: Boolean = false
        private set

    /**
     * Conecta ao relé, espera o pareamento e abre a porta local.
     * Timeout generoso: a máquina InstaBox pode estar saindo da pausa.
     */
    suspend fun start(): Int = kotlinx.coroutines.withContext(Dispatchers.IO) {
        onStatus("Conectando ao relé VPS…")
        val client = WsClient(VpsRelay.ctrlUrl(relayUrl, deviceId, token))
        client.connect(30_000)
        ws = client

        // Prova ed25519 do relé v4 (key pinning à la RustDesk): o PRIMEIRO frame
        // é a assinatura do servidor sobre a Sec-WebSocket-Key DESTE cliente.
        // Relé falso / MITM = conexão recusada antes de qualquer dado.
        val relayPub = com.revivelink.BuildConfig.VPS_RELAY_PUBKEY
        if (relayPub.isNotBlank()) {
            val proof = client.readMessage()
            val sig = Regex("\"sig\"\\s*:\\s*\"([^\"]+)\"")
                .find(String(proof.data, Charsets.UTF_8))?.groupValues?.get(1)
            val okProof = proof.opcode == WsFrame.OP_TEXT && sig != null &&
                com.revivelink.security.Ed25519.verifyServerProof(relayPub, client.lastWsKey, sig)
            if (!okProof) {
                client.close()
                ws = null
                throw IllegalStateException(
                    "Relé VPS não autêntico (prova ed25519 falhou). " +
                        "A chave pública embutida não corresponde ao servidor."
                )
            }
            onStatus("Relé autêntico (ed25519 ✓)")
        }

        val paired = kotlinx.coroutines.CompletableDeferred<Boolean>()
        var failMsg: String? = null
        val reader = scope.launch {
            try {
                while (true) {
                    val msg = client.readMessage()
                    if (msg.opcode == WsFrame.OP_TEXT) {
                        val text = String(msg.data, Charsets.UTF_8)
                        when {
                            text.contains("\"paired\"") -> {
                                onStatus("Pareado com o alvo via relé.")
                                paired.complete(true)
                            }
                            text.contains("\"device_offline\"") -> {
                                onStatus("Alvo offline no relé — o Helper não está conectado.")
                                paired.complete(false)
                            }
                            text.contains("\"device_busy\"") -> {
                                onStatus("Alvo já está sob controle por outra sessão.")
                                paired.complete(false)
                            }
                            text.contains("\"adb_error\"") -> {
                                // o alvo reportou o problema concreto (porta 5555 ausente)
                                val msgText = try {
                                    org.json.JSONObject(text).optString("msg", "")
                                } catch (_: Throwable) {
                                    ""
                                }
                                failMsg = msgText.ifBlank { "O alvo não tem a porta ADB 5555 ativa." }
                                onStatus(failMsg ?: "")
                                paired.complete(false)
                            }
                            text.contains("\"status\"") -> {
                                val adbOk = try {
                                    org.json.JSONObject(text).optBoolean("adb5555")
                                } catch (_: Throwable) {
                                    null
                                }
                                if (adbOk == true) onStatus("Alvo pronto: porta ADB 5555 ativa.")
                            }
                        }
                    } else {
                        val target = activeClient
                        if (target != null && !target.isClosed) {
                            try {
                                target.getOutputStream().write(msg.data)
                                target.getOutputStream().flush()
                            } catch (_: Throwable) {}
                        }
                    }
                }
            } catch (_: Throwable) {
                paired.complete(false)
            }
        }

        onStatus("Esperando o Helper do alvo aparecer no relé…")
        val ok = try {
            kotlinx.coroutines.withTimeoutOrNull(75_000L) { paired.await() } ?: false
        } catch (_: Throwable) {
            false
        }
        if (!ok) {
            reader.cancel()
            client.close()
            throw IllegalStateException(
                failMsg
                    ?: "O relé VPS não pareou com o alvo $deviceId. Inicie a máquina (botão INICIAR) e instale/abra o Helper no alvo."
            )
        }

        // keepalive: ping a cada 15 s enquanto a ponte viver
        scope.launch {
            while (isAlive) {
                kotlinx.coroutines.delay(15_000)
                try {
                    client.sendPing()
                } catch (_: Throwable) {
                    try {
                        client.close()
                    } catch (_: Throwable) {}
                    break
                }
            }
        }

        val srv = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        server = srv
        localPort = srv.localPort
        isAlive = true

        scope.launch {
            while (isAlive && !srv.isClosed) {
                try {
                    val accepted = srv.accept()
                    accepted.tcpNoDelay = true
                    activeClient?.close()
                    activeClient = accepted
                    // escritor: bytes do Dadb -> relé
                    scope.launch {
                        val out = try {
                            accepted.getInputStream()
                        } catch (_: Throwable) {
                            return@launch
                        }
                        val buf = ByteArray(8 * 1024)
                        try {
                            while (true) {
                                val n = out.read(buf)
                                if (n < 0) break
                                if (n > 0) client.sendBinary(buf.copyOf(n))
                            }
                        } catch (_: Throwable) {}
                    }
                } catch (_: Throwable) {
                    break
                }
            }
        }

        onStatus("Ponte VPS pronta em 127.0.0.1:$localPort")
        localPort
    }

    fun stop() {
        isAlive = false
        try {
            activeClient?.close()
        } catch (_: Throwable) {}
        try {
            server?.close()
        } catch (_: Throwable) {}
        try {
            ws?.close()
        } catch (_: Throwable) {}
        scope.cancel()
    }
}

/** Cache de pontes por aparelho (uma sessão VPS por deviceId). */
object VpsBridges {
    private val bridges = mutableMapOf<String, RelayBridge>()
    private val lock = Any()

    fun activePort(deviceId: String): Int? = synchronized(lock) {
        val b = bridges[deviceId]
        if (b != null && b.isAlive) b.localPort else null
    }

    fun get(deviceId: String): RelayBridge? = synchronized(lock) {
        val b = bridges[deviceId]
        if (b != null && b.isAlive) b else null
    }

    suspend fun connectTo(
        deviceId: String,
        relayUrl: String,
        token: String,
        onStatus: (String) -> Unit = {}
    ): RelayBridge = synchronized(lock) {
        bridges[deviceId]?.stop()
        val bridge = RelayBridge(deviceId, relayUrl, token, onStatus)
        bridges[deviceId] = bridge
        bridge
    }

    fun stop(deviceId: String) = synchronized(lock) {
        bridges.remove(deviceId)?.stop()
    }
}
