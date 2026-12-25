package com.revivelink.host

import org.junit.AfterClass
import org.junit.Assert.assertEquals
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
        private var relayProcess: Process? = null
        private lateinit var relayLog: StringBuilder

        @JvmStatic
        @BeforeClass
        fun startRelay() {
            relayLog = StringBuilder()
            val relayScript = System.getenv("RELAY_SCRIPT")
                ?: "/home/z/my-project/scripts/relay_server.py"
            relayProcess = ProcessBuilder("python3", relayScript).apply {
                environment()["ADBSTRAKER_PORT"] = "$RELAY_PORT"
                environment()["ADBSTRAKER_TOKEN"] = TOKEN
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
                val m = Regex("\"device\"\\s*:\\s*\"([^\"]+)\"").find(json)
                if (m != null && m.groupValues[1] == expected) return m.groupValues[1]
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
        adbPort = adbPort
    )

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
