package com.revivelink

import com.revivelink.vps.DeviceRegistry
import com.revivelink.vps.DeviceRegistryStore
import com.revivelink.vps.RelayDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registro local: aparelhos offline continuam visíveis, com hora em minúsculas. */
class DeviceRegistryTest {

    private fun dev(id: String, online: Boolean, lastSeen: Long? = null, name: String = id) =
        RelayDevice(device = id, name = name, online = online, lastSeen = lastSeen)

    @Test
    fun `aparelho offline continua na lista depois de cair`() {
        val now = System.currentTimeMillis()
        val stored = listOf(dev("alvo1", online = false, lastSeen = now - 60_000, name = "Fujitsu arrows"))
        val live = emptyList<RelayDevice>()
        val merged = DeviceRegistry.mergeDevices(live, stored, nowMs = now)
        assertEquals(1, merged.size)
        assertFalse(merged[0].online)
        assertEquals("Fujitsu arrows", merged[0].name)
    }

    @Test
    fun `aparelho que volta online atualiza sem duplicar`() {
        val now = System.currentTimeMillis()
        val stored = listOf(dev("alvo1", online = false, lastSeen = now - 3_600_000))
        val live = listOf(dev("alvo1", online = true, lastSeen = now))
        val merged = DeviceRegistry.mergeDevices(live, stored, nowMs = now)
        assertEquals(1, merged.size)
        assertTrue(merged[0].online)
    }

    @Test
    fun `historico antigo demais expira`() {
        val now = System.currentTimeMillis()
        val stored = listOf(dev("velho", online = false, lastSeen = now - 200L * 24 * 60 * 60 * 1000))
        val merged = DeviceRegistry.mergeDevices(emptyList(), stored, nowMs = now)
        assertTrue(merged.isEmpty())
    }

    @Test
    fun `online vem antes de offline e offline por recencia`() {
        val now = System.currentTimeMillis()
        val stored = listOf(
            dev("a", online = false, lastSeen = now - 10_000),
            dev("b", online = false, lastSeen = now - 5_000),
            dev("c", online = false, lastSeen = now - 60_000)
        )
        val live = listOf(dev("c2", online = true, lastSeen = now))
        val merged = DeviceRegistry.mergeDevices(live, stored, nowMs = now)
        assertEquals(listOf("c2", "b", "a", "c"), merged.map { it.device })
    }

    @Test
    fun `data e hora em letras minusculas`() {
        // 2025-12-28 14:05 local → «28 dez 2025, às 14:05» tudo minúsculo
        val cal = java.util.Calendar.getInstance()
        cal.set(2025, java.util.Calendar.DECEMBER, 28, 14, 5, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        val txt = DeviceRegistry.formatLowercase(cal.timeInMillis)
        assertTrue("sem maiúsculas: $txt", txt == txt.lowercase())
        assertTrue("mês deve ser dez: $txt", txt.contains(" dez "))
        assertTrue("ano deve estar lá: $txt", txt.contains("2025"))
        assertTrue("hora deve estar lá: $txt", txt.contains("14:05"))
        assertEquals("sem registro", DeviceRegistry.formatLowercase(null))
    }

    @Test
    fun `store serializa e lê de volta`() {
        val devices = listOf(
            RelayDevice("d1", "Aparelho A", true, busy = false, adb5555 = true,
                since = 1_000_000L, lastSeen = 2_000_000L),
            RelayDevice("d2", "Aparelho B", false, busy = false, adb5555 = null,
                since = null, lastSeen = 3_000_000L)
        )
        val store = DeviceRegistryStore.toDevices(jsonString(devices))
        assertEquals(2, store.size)
        assertEquals("Aparelho A", store[0].name)
        assertTrue(store[0].online)
        assertEquals(3_000_000L, store[1].lastSeen)
        assertEquals(null, store[1].adb5555)
    }

    private fun jsonString(devices: List<RelayDevice>): String {
        val arr = org.json.JSONArray()
        for (d in devices) {
            arr.put(org.json.JSONObject().apply {
                put("device", d.device)
                put("name", d.name)
                put("online", d.online)
                put("busy", d.busy)
                put("adb5555", d.adb5555 ?: org.json.JSONObject.NULL)
                put("since", d.since ?: org.json.JSONObject.NULL)
                put("last_seen", d.lastSeen ?: org.json.JSONObject.NULL)
            })
        }
        return arr.toString()
    }
}
