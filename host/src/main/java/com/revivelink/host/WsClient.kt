package com.revivelink.host

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.net.ssl.SSLSocketFactory

/** URL do relé para o Helper (mesmas regras do app). */
object RelayUrls {
    fun encodeQuery(value: String): String = java.net.URLEncoder.encode(value, Charsets.UTF_8)

    fun helperUrl(baseUrl: String, deviceId: String, name: String, token: String): String =
        "$baseUrl/?role=helper&device=${encodeQuery(deviceId)}&name=${encodeQuery(name)}&token=${encodeQuery(token)}"

    fun expectedAccept(wsKeyB64: String): String {
        val sha1 = MessageDigest.getInstance("SHA-1")
            .digest((wsKeyB64 + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII))
        return Base64.getEncoder().encodeToString(sha1)
    }
}

/** Frame WebSocket — codec (espelho do app, sem dependências Android). */
object WsFrame {
    const val OP_CONT = 0x0
    const val OP_TEXT = 0x1
    const val OP_BINARY = 0x2
    const val OP_CLOSE = 0x8
    const val OP_PING = 0x9
    const val OP_PONG = 0xA
}

/**
 * Cliente WebSocket mínimo (RFC 6455) sem dependências — espelho do
 * WsClient do app, para o Helper falar com o AdbStraker Relay (wss).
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
        // Depois do handshake: leitura sem timeout — a vitalidade é garantida
        // por pings do próprio cliente (15 s) e pelo heartbeat do servidor.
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
            append("User-Agent: AdbStraker-Helper/1.5.0\r\n")
            append("\r\n")
        }
        output?.write(request.toByteArray(Charsets.US_ASCII))
        output?.flush()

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
        val headerEnd = indexOf(raw, marker)
        if (headerEnd >= 0) {
            val after = headerEnd + marker.size
            if (raw.size > after) {
                leftover = raw.copyOfRange(after, raw.size)
            }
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
        if (accept != RelayUrls.expectedAccept(wsKey)) {
            throw IllegalStateException("ws handshake: accept inválido")
        }
    }

    fun sendBinary(data: ByteArray) = sendFrame(WsFrame.OP_BINARY, data)

    /** Ping de keepalive (mantém NATs vivos e detecta morte do TCP). */
    fun sendPing() = sendFrame(WsFrame.OP_PING, ByteArray(0))

    fun sendText(text: String) = sendFrame(WsFrame.OP_TEXT, text.toByteArray(Charsets.UTF_8))

    private fun sendFrame(opcode: Int, payload: ByteArray) {
        val maskKey = ByteArray(4).also { random.nextBytes(it) }
        val maskBit = 0x80
        val lenHeader = when {
            payload.size < 126 -> byteArrayOf(payload.size.toByte())
            payload.size < 65536 -> byteArrayOf(
                126.toByte(),
                ((payload.size shr 8) and 0xFF).toByte(),
                (payload.size and 0xFF).toByte()
            )
            else -> byteArrayOf(
                127.toByte(), 0, 0, 0, 0,
                ((payload.size shr 24) and 0xFF).toByte(),
                ((payload.size shr 16) and 0xFF).toByte(),
                ((payload.size shr 8) and 0xFF).toByte(),
                (payload.size and 0xFF).toByte()
            )
        }
        val header = ByteArray(lenHeader.size + 1)
        header[0] = (0x80 or opcode).toByte()
        lenHeader.copyInto(header, 1)
        header[1] = (header[1].toInt() or maskBit).toByte()
        val masked = ByteArray(payload.size) { i ->
            (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
        }
        synchronized(writeLock) {
            val out = output ?: return
            out.write(header)
            out.write(maskKey)
            out.write(masked)
            out.flush()
        }
    }

    private fun indexOf(data: ByteArray, pattern: ByteArray): Int {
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
            val rest = readExact(n - out.size)
            return out + rest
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

    /** Lê a próxima mensagem (texto/binário), tratando ping, close e fragmentação. */
    fun readMessage(): Pair<Int, ByteArray> {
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
                WsFrame.OP_PING -> sendFrame(WsFrame.OP_PONG, payload)
                WsFrame.OP_PONG -> Unit
                WsFrame.OP_CLOSE -> {
                    isOpen = false
                    throw EOFException("ws fechado pelo servidor")
                }
                WsFrame.OP_CONT -> {
                    acc += payload
                    if ((b0 and 0x80) != 0) return WsFrame.OP_TEXT to acc
                }
                else -> {
                    if ((b0 and 0x80) != 0) return opcode to payload
                    acc = payload
                }
            }
        }
    }

    fun close() {
        isOpen = false
        try {
            socket?.close()
        } catch (_: Throwable) {}
    }
}
