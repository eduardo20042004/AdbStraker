package com.revivelink

import com.revivelink.tailscale.TailscaleParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TailscaleParsersTest {

    @Test
    fun parse_officialApiV2Response() {
        val json = """
        {
          "devices": [
            {
              "id": "723456789",
              "name": "itel-a667l.tailnet1234.ts.net",
              "os": "android",
              "online": true,
              "addresses": ["100.64.0.12", "fd7a:115c:a1e0::1"]
            },
            {
              "id": "723456790",
              "name": "controller-phone.tailnet1234.ts.net",
              "os": "android",
              "online": false,
              "addresses": ["100.64.0.99"]
            }
          ]
        }
        """.trimIndent()

        val result = TailscaleParsers.parseDevicesJson(json)

        assertTrue(result.isSuccess)
        val devices = result.getOrThrow()
        assertEquals(2, devices.size)
        assertEquals("itel-a667l.tailnet1234.ts.net", devices[0].name)
        assertTrue(devices[0].online)
        // IPv6 is filtered out; only the 100.x IPv4 is kept
        assertEquals(listOf("100.64.0.12"), devices[0].addresses)
        assertEquals("100.64.0.12", devices[0].preferredIp)
        assertFalse(devices[1].online)
    }

    @Test
    fun parse_nodeWrapperVariant() {
        val json = """
        {"node": [{"id": "1", "name": "nas.home.ts.net", "os": "linux", "online": true, "addresses": ["100.100.1.1"]}]}
        """.trimIndent()
        val devices = TailscaleParsers.parseDevicesJson(json).getOrThrow()
        assertEquals(1, devices.size)
        assertEquals("100.100.1.1", devices[0].preferredIp)
    }

    @Test
    fun parse_invalidJsonFailsGracefully() {
        assertTrue(TailscaleParsers.parseDevicesJson("not json").isFailure)
        assertTrue(TailscaleParsers.parseDevicesJson("{\"other\": []}").isFailure)
    }

    @Test
    fun preferredIp_fallsBackToFirstAddress() {
        val json = """
        {"devices": [{"id": "2", "name": "x.ts.net", "os": "", "online": false, "addresses": ["10.0.0.5"]}]}
        """.trimIndent()
        val device = TailscaleParsers.parseDevicesJson(json).getOrThrow().first()
        assertEquals("10.0.0.5", device.preferredIp)
    }

    @Test
    fun apiKeyValidation() {
        assertTrue(TailscaleParsers.validateApiKey("tskey-api-abcdef123456"))
        assertTrue(TailscaleParsers.validateApiKey("tskey-auth-abcdef123456"))
        assertFalse(TailscaleParsers.validateApiKey("short"))
        assertFalse(TailscaleParsers.validateApiKey(""))
    }
}
