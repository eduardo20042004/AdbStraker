package com.revivelink

import com.revivelink.tailscale.TailscaleGate
import com.revivelink.tailscale.TailscaleParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TailscaleGateAndOAuthTest {

    @Test
    fun gate_acceptsConfiguredPasswordHash() {
        // The access key must verify without storing the plaintext anywhere
        assertTrue(TailscaleGate.sha256Hex("2004").startsWith("483029d526219f81"))
    }

    @Test
    fun gate_rejectsWrongPasswords() {
        assertFalse(TailscaleGate.verify("2003"))
        assertFalse(TailscaleGate.verify("2005"))
        assertFalse(TailscaleGate.verify(""))
    }

    @Test
    fun gate_verifyAcceptsExactPassword() {
        assertTrue(TailscaleGate.verify("2004"))
    }

    @Test
    fun oauthTokenResponse_parsesAccessTokenAndExpiry() {
        val json = """{"access_token":"tskey-token-co123","token_type":"Bearer","expires_in":3599,"scope":"devices:core:read"}"""
        val parsed = TailscaleParsers.parseTokenResponse(json)
        assertTrue(parsed.isSuccess)
        val (token, expires) = parsed.getOrThrow()
        assertEquals("tskey-token-co123", token)
        assertEquals(3599L, expires)
    }

    @Test
    fun oauthTokenResponse_invalidFailsGracefully() {
        assertTrue(TailscaleParsers.parseTokenResponse("not json").isFailure)
        assertTrue(TailscaleParsers.parseTokenResponse("""{"error":"bad"}""").isFailure)
    }

    @Test
    fun parser_onlineFallsBackToConnectedToControl() {
        val json = """
        {"devices": [{"id":"9","name":"801fj.tail.ts.net","os":"android","connectedToControl":true,
          "lastSeen":"2026-12-20T19:09:30Z","addresses":["100.73.152.124"]}]}
        """.trimIndent()
        val devices = TailscaleParsers.parseDevicesJson(json).getOrThrow()
        assertEquals(1, devices.size)
        assertTrue(devices[0].online)
        assertEquals("2026-12-20T19:09:30Z", devices[0].lastSeen)
        assertEquals("100.73.152.124", devices[0].preferredIp)
    }
}
