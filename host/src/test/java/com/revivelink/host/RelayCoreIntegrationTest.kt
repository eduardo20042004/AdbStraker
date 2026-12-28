package com.revivelink.host

import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Teste de INTEGRAÇÃO em JVM real: sobe o relé local (scripts/relay_server.py)
 * e valida o fluxo inteiro do Helper — registro na lista, adb_error quando a
 * porta 5555 não responde, e pipe ADB bidirecional com adbd presente.
 * Roda via scripts/run_host_integration.sh (JUnitCore standalone) OU via
 * gradle; na máquina InstaBox: kit em /data/junit.
 */
class RelayCoreIntegrationTest {

    companion object {
        private const val RELAY_PORT = 9352
        private const val TOKEN = "test-token-integration"
        // semente ed25519 FIXA do relé de teste (não é segredo — só teste)
        private const val TEST_SEED_B64 = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="
        private const val TEST_PUB_B64 = "A6EHv/POEL4dcN0Y50vAmWfk1jCbpQ1fHdyGZBJVMbg="
        private var relayProcess: Process? = null
        private lateinit var relayLog: StringBuilder

        @JvmStatic
        @BeforeClass
        fun startRelay() {
            relayLog = StringBuilder()
            val relayScript = System.getenv("RELAY_SCRIPT")
                ?: if (java.io.File("scripts/relay_server.py").exists()) "scripts/relay_server.py"
                else "../scripts/relay_server.py"
            relayProcess = ProcessBuilder("python3", relayScript).apply {
                environment()["ADBSTRAKER_PORT"] = "$RELAY_PORT"
                environment()["ADBSTRAKER_TOKEN"] = TOKEN
                environment()["ADBSTRAKER_SEED_B64"] = TEST_SEED_B64
                environment()["ADBSTRAKER_REGISTRY"] =
                    java.nio.file.Files.createTempDirectory("reg").resolve("registry.json").toString()
                redirectErrorStream(true)
            }.start()
            thread(isDaemon = true) {
                relayProcess!!.inputStream.bufferedReader().forEachLine { relayLog.appendLine(it) }
            }
            val deadline = System.currentTimeMillis() + 20_000
            var open = false
            while (System.currentTimeMillis() < deadline && !open) {
                open = try {
                    Socket().use { it.connect(InetSocketAddress("127.0.0.1", RELAY_PORT), 500); true }
                } catch (_: Throwable) {
                    Thread.sleep(250); false
                }
            }
            assertTrue("relé local de teste não subiu em 20s\n${relayLog.takeLast(600)}", open)
        }

        @JvmStatic
        @AfterClass
        fun stopRelay() {
            relayProcess?.destroy()
        }

        private fun httpGet(urlStr: String): String {
            val c = URL(urlStr).openConnection() as HttpURLConnection
            c.connectTimeout = 5000
            c.readTimeout = 5000
            return BufferedReader(InputStreamReader(c.inputStream)).use { it.readText() }
        }

        private fun waitForDeviceId(expected: String): String {
            val deadline = System.currentTimeMillis() + 25_000
            while (System.currentTimeMillis() < deadline) {
                val json = try { httpGet("http://127.0.0.1:$RELAY_PORT/devices") } catch (_: Throwable) { "" }
                val ids = Regex("\"device\"\\s*:\\s*\"([^\"]+)\"").findAll(json)
                    .map { it.groupValues[1] }.toList()
                if (ids.contains(expected)) return expected
                Thread.sleep(300)
            }
            fail("aparelho $expected não apareceu no relé: ${relayLog.takeLast(400)}")
            return ""
        }

        private fun ctrlUrl(deviceId: String): String =
            RelayUrls.helperUrl("ws://127.0.0.1:$RELAY_PORT", deviceId, "ctrl-teste", TOKEN)
                .replace("role=helper", "role=ctrl")
    }

    private fun newCore(adbPort: Int, device: String): RelayCore = RelayCore(
        deviceId = device,
        name = "Aparelho de Teste",
        baseUrl = "ws://127.0.0.1:$RELAY_PORT",
        token = TOKEN,
        relayPubKeyB64 = TEST_PUB_B64,
        adbPort = adbPort,
        opsProvider = object : OpsProvider {
            override fun deviceInfo(): Map<String, String> =
                mapOf("modelo" to "Teste-JVM", "android" to "37")
            override fun battery(): Map<String, String> =
                mapOf("nivel" to "87", "carregando" to "false")
        }
    )

    @Test
    fun `server_proof do rele v4 e exigido e verificado`() {
        // chave certa: a prova passa e o aparelho se registra
        val core = newCore(59997, "dev-proof")
        core.start()
        try {
            waitForDeviceId("dev-proof")
        } finally {
            core.stop()
        }
        // relé FALSO (não tem a chave privada): helper recebe prova podre e
        // NÃO fala mais nada — sem status, sem hb, sem binário
        val fake = ServerSocket(RELAY_PORT + 1)
        val fakeThread = thread(isDaemon = true) {
            val s = try { fake.accept() } catch (_: Throwable) { return@thread }
            val ins = s.getInputStream()
            val req = StringBuilder()
            val buf = ByteArray(2048)
            var n = ins.read(buf)
            while (n > 0 && !req.contains("\r\n\r\n")) {
                req.append(String(buf, 0, n, Charsets.US_ASCII))
                n = ins.read(buf)
            }
            val wsKey = Regex("Sec-WebSocket-Key: (.*)").find(req.toString())
                ?.groupValues?.get(1)?.trim() ?: ""
            val accept = RelayUrls.expectedAccept(wsKey)
            s.getOutputStream().write(
                ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n" +
                    "Connection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n")
                    .toByteArray(Charsets.US_ASCII)
            )
            s.getOutputStream().flush()
            // prova INVÁLIDA (assinatura de mentira)
            s.getOutputStream().write(
                buildFrameBytes(WsFrame.OP_TEXT,
                    "{\"type\":\"server_proof\",\"v\":4,\"sig\":\"AAAAQUJDREVGRw==\"}")
            )
            s.getOutputStream().flush()
            // agora escuta: nada deve chegar por 3 s
            s.soTimeout = 3_000
            val silence = try {
                val b = ByteArray(512)
                ins.read(b)
            } catch (_: Throwable) {
                -1 // timeout = silêncio = correto
            }
            if (silence > 0) {
                fakeSilenceFailed = true
            }
            s.close()
        }
        val badCore = RelayCore(
            deviceId = "dev-proof-mau",
            name = "Aparelho de Teste",
            baseUrl = "ws://127.0.0.1:${RELAY_PORT + 1}",
            token = TOKEN,
            relayPubKeyB64 = TEST_PUB_B64,
            adbPort = 59997
        )
        badCore.start()
        try {
            Thread.sleep(5_000)
            assertFalse("helper FALOU com um relé falso!", fakeSilenceFailed)
        } finally {
            badCore.stop()
            fake.close()
            fakeThread.interrupt()
        }
    }

    @Volatile
    private var fakeSilenceFailed = false

    /** Frame WS mínimo (sem mask — o relé aceita? não: cliente deve mascarar; aqui só teste de leitura não acontece) */
    private fun buildFrameBytes(opcode: Int, payload: String): ByteArray {
        val p = payload.toByteArray(Charsets.UTF_8)
        val head = if (p.size < 126) byteArrayOf((0x80 or opcode).toByte(), p.size.toByte())
        else byteArrayOf((0x80 or opcode).toByte(), 126, (p.size shr 8).toByte(), p.size.toByte())
        return head + p
    }

    @Test
    fun `ops de estado respondem por texto quando o pipe nao esta aberto`() {
        val core = newCore(59996, "dev-ops") // porta morta → sem pipe
        core.start()
        try {
            waitForDeviceId("dev-ops")
            val ctrl = WsClient(ctrlUrl("dev-ops"))
            ctrl.connect(6_000)
            // pareia (adb_error pode chegar — porta 59996 não existe)
            val pairDeadline = System.currentTimeMillis() + 15_000
            var paired = false
            while (System.currentTimeMillis() < pairDeadline && !paired) {
                val (op, data) = ctrl.readMessage()
                if (op == WsFrame.OP_TEXT && String(data).contains("paired")) paired = true
            }
            assertTrue("pareamento não chegou", paired)

            val ops = listOf(
                "{\"op\":\"ping\"}" to "\"op\":\"ping\".*\"ok\":true",
                "{\"op\":\"deviceinfo\"}" to "\"info\".*\"modelo\":\"Teste-JVM\"",
                "{\"op\":\"battery\"}" to "\"nivel\":\"87\"",
                "{\"op\":\"xpto\"}" to "\"ok\":false"
            )
            for ((payload, expect) in ops) {
                ctrl.sendBinary(payload.toByteArray(Charsets.UTF_8))
                val deadline = System.currentTimeMillis() + 10_000
                var got = ""
                while (System.currentTimeMillis() < deadline && got.isEmpty()) {
                    val (op, data) = ctrl.readMessage()
                    val s = String(data)
                    if (op == WsFrame.OP_TEXT && s.contains("op_result")) {
                        if (Regex(expect).containsMatchIn(s)) got = s
                    }
                }
                assertTrue("resposta da op '$payload' não bateu ($expect): $got",
                    got.isNotEmpty())
            }
        } finally {
            core.stop()
        }
    }

    @Test
    fun `helper registra no rele e relata adb_error quando a porta 5555 nao responde`() {
        val core = newCore(59999, "dev-erro") // nada escuta aqui — «sem porta 5555»
        core.start()
        try {
            waitForDeviceId("dev-erro")

            val ctrl = WsClient(ctrlUrl("dev-erro"))
            ctrl.connect(6_000)

            // O adb_error pode chegar antes ou depois de paired/controller_connected
            // (corrida benigna entre as escritas do relé) — ler até vê-lo.
            val deadline = System.currentTimeMillis() + 15_000
            var got = ""
            var sawPairing = false
            while (System.currentTimeMillis() < deadline) {
                val (op, data) = ctrl.readMessage()
                val s = String(data)
                if (op == WsFrame.OP_TEXT) {
                    if (s.contains("adb_error")) {
                        got = s
                        break
                    }
                    if (s.contains("paired") || s.contains("controller_connected")) {
                        sawPairing = true
                    }
                }
            }
            assertTrue("nenhum pareamento visto antes do adb_error", sawPairing)
            assertTrue(
                "helper não relatou adb_error (morte silenciosa!): $got",
                got.contains("adb_error") && got.contains("5555")
            )
        } finally {
            core.stop()
        }
    }

    @Test
    fun `bytes adb atravessam o rele nos dois sentidos com adbd presente`() {
        val fakeAdbd = ServerSocket(5555)
        val received = ArrayBlockingQueue<ByteArray>(16)
        val acceptor = thread {
            while (!fakeAdbd.isClosed) {
                val s = try {
                    fakeAdbd.accept()
                } catch (_: Throwable) {
                    return@thread
                }
                thread {
                    try {
                        val buf = ByteArray(4096)
                        while (true) {
                            val n = s.getInputStream().read(buf)
                            if (n < 0) break
                            if (n > 0) {
                                received.put(buf.copyOf(n))
                                s.getOutputStream().write(buf.copyOf(n)) // ecoa como um adbd
                                s.getOutputStream().flush()
                            }
                        }
                    } catch (_: Throwable) {}
                }
            }
        }

        val core = newCore(5555, "dev-pipe")
        core.start()
        try {
            waitForDeviceId("dev-pipe")

            val ctrl = WsClient(ctrlUrl("dev-pipe"))
            ctrl.connect(6_000)

            // espera o pareamento completo (as mensagens de controle podem
            // chegar em ordem variável)
            val deadline = System.currentTimeMillis() + 15_000
            var sawConnected = false
            while (System.currentTimeMillis() < deadline && !sawConnected) {
                val (op, data) = ctrl.readMessage()
                if (op == WsFrame.OP_TEXT && String(data).contains("controller_connected")) {
                    sawConnected = true
                }
            }
            assertTrue("controller_connected não chegou ao ctrl", sawConnected)

            // envia e reenvia CNXN até o adbd falso receber (como o dadb real)
            val cnxn = byteArrayOf(0x43, 0x4E, 0x58, 0x4E)
            var first = byteArrayOf()
            val resendDeadline = System.currentTimeMillis() + 12_000
            while (System.currentTimeMillis() < resendDeadline && first.isEmpty()) {
                ctrl.sendBinary(cnxn)
                var waited = 0
                while (waited < 1200 && first.isEmpty()) {
                    first = received.poll(100, TimeUnit.MILLISECONDS) ?: byteArrayOf()
                    waited += 100
                }
            }
            assertTrue("bytes não chegaram ao adbd falso", first.contentEquals(cnxn))

            var back: ByteArray? = null
            while (System.currentTimeMillis() < deadline) {
                val (op, data) = ctrl.readMessage()
                if (op == WsFrame.OP_BINARY && data.size == 4) {
                    back = data
                    break
                }
            }
            assertTrue("eco do adbd não voltou ao controlador", back != null && back!!.contentEquals(cnxn))
        } finally {
            core.stop()
            fakeAdbd.close()
            acceptor.interrupt()
        }
    }

    @Test
    fun `reconexao volta ao ar depois da queda`() {
        val core = newCore(59998, "dev-recon")
        core.start()
        waitForDeviceId("dev-recon")
        core.stop()
        val core2 = newCore(59998, "dev-recon2")
        core2.start()
        try {
            waitForDeviceId("dev-recon2")
        } finally {
            core2.stop()
        }
    }
}
