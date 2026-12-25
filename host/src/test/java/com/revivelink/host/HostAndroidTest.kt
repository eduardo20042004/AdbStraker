package com.revivelink.host

import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Testes Android do Helper (Robolectric): tela de status e cola do
 * RelayClient. O comportamento de REDE do relé é validado em
 * RelayCoreIntegrationTest (JVM real).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class HostAndroidTest {

    @Test
    fun `tela de status abre, inicia serviço e reflete estado sem crash`() {
        ActivityScenario.launch(HeadlessTriggerActivity::class.java)
        Thread.sleep(300)
        assertTrue(RelayClient.status.value.isNotBlank())
    }

    @Test
    fun `relayClient com endpoint morto publica estado de reconexão sem hang`() {
        val client = RelayClient(
            ApplicationProvider.getApplicationContext(),
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.Job()),
            baseUrl = "ws://127.0.0.1:1", // porta 1 — recusa imediata
            relayToken = "t",
            adbPort = 5555
        )
        client.start()
        try {
            val deadline = System.currentTimeMillis() + 15_000
            var st = ""
            while (System.currentTimeMillis() < deadline) {
                st = RelayClient.status.value
                if (st.startsWith("reconectando")) break
                Thread.sleep(200)
            }
            assertEquals(true, st.startsWith("reconectando"))
        } finally {
            client.stop()
        }
    }
}
