package com.revivelink

import com.revivelink.vps.InstaBoxClient
import com.revivelink.vps.RelayDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstaBoxClientTest {

    @Test
    fun `machineStateFromJson extrai estado`() {
        assertEquals("suspended", InstaBoxClient.machineStateFromJson("{\"state\":\"suspended\",\"id\":\"m_1\"}"))
        assertEquals("running", InstaBoxClient.machineStateFromJson("{\"state\":\"running\"}"))
        assertNull(InstaBoxClient.machineStateFromJson("{\"id\":\"m_1\"}"))
        assertNull(InstaBoxClient.machineStateFromJson("lixo {"))
    }

    @Test
    fun `operationStateFromJson acompanha ciclo de vida`() {
        assertEquals("queued", InstaBoxClient.operationStateFromJson("{\"state\":\"queued\"}"))
        assertEquals("succeeded", InstaBoxClient.operationStateFromJson("{\"state\":\"succeeded\"}"))
        assertEquals("failed", InstaBoxClient.operationStateFromJson("{\"state\":\"failed\"}"))
    }

    @Test
    fun `machineIdFromStartResponse pega id da operacao`() {
        assertEquals("op_123", InstaBoxClient.machineIdFromStartResponse("{\"id\":\"op_123\",\"type\":\"start\",\"state\":\"queued\"}"))
        assertNull(InstaBoxClient.machineIdFromStartResponse("{\"erro\":true}"))
    }

    @Test
    fun `devicesFromJson converte lista do rele`() {
        val json = """
            {"devices":[
              {"device":"d1","name":"Alvo Sala","online":true,"busy":false},
              {"device":"d2","name":"d2","online":true,"busy":true}
            ],"now":1.0}
        """.trimIndent()
        val list = InstaBoxClient.devicesFromJson(json)
        assertEquals(2, list.size)
        assertEquals(RelayDevice("d1", "Alvo Sala", true, false), list[0])
        assertTrue(list[1].busy)
    }

    @Test
    fun `devicesFromJson carrega estado da porta adb do helper`() {
        val json = """
            {"devices":[{"device":"d9","name":"Alvo","online":true,"busy":false,"adb5555":true},
             {"device":"d10","name":"Outro","online":true,"busy":false,"adb5555":false}]}
        """.trimIndent()
        val list = InstaBoxClient.devicesFromJson(json)
        assertEquals(2, list.size)
        assertEquals(true, list[0].adb5555)
        assertEquals(false, list[1].adb5555)
    }

    @Test
    fun `devicesFromJson com resposta vazia ou quebrada`() {
        assertTrue(InstaBoxClient.devicesFromJson("{\"devices\":[]}").isEmpty())
        assertTrue(InstaBoxClient.devicesFromJson("não é json").isEmpty())
    }
}
