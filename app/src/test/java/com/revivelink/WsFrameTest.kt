package com.revivelink

import com.revivelink.vps.WsFrame
import com.revivelink.vps.VpsRelay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WsFrameTest {

    @Test
    fun `accept key segue o vetor de exemplo do RFC 6455`() {
        // Exemplo canônico da RFC 6455 §1.3
        assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", VpsRelay.expectedAccept("dGhlIHNhbXBsZSBub25jZQ=="))
    }

    @Test
    fun `encode decode roundtrip pequeno mascarado`() {
        val mask = byteArrayOf(0x12, 0x34, 0x56, 0x78)
        val payload = "ola adb".toByteArray(Charsets.UTF_8)
        val enc = WsFrame.encode(WsFrame.OP_BINARY, payload, mask)
        val buf = enc.header + mask + enc.maskedPayload
        val (dec, consumed) = WsFrame.decode(buf)!!
        assertTrue(dec.fin)
        assertEquals(WsFrame.OP_BINARY, dec.opcode)
        assertEquals("ola adb", String(dec.payload, Charsets.UTF_8))
        assertEquals(buf.size, consumed)
    }

    @Test
    fun `encode decode payload de 126 bytes usa header extendido`() {
        val payload = ByteArray(126) { it.toByte() }
        val enc = WsFrame.encode(WsFrame.OP_BINARY, payload, null)
        assertEquals(126.toByte(), enc.header[1])
        val buf = enc.header + enc.maskedPayload
        val (dec, _) = WsFrame.decode(buf)!!
        assertEquals(126, dec.payload.size)
    }

    @Test
    fun `encode decode payload grande usa header de 64 bits`() {
        val payload = ByteArray(70_000) { (it % 251).toByte() }
        val enc = WsFrame.encode(WsFrame.OP_BINARY, payload, null)
        assertEquals(127.toByte(), enc.header[1])
        val (dec, _) = WsFrame.decode(enc.header + enc.maskedPayload)!!
        assertEquals(70_000, dec.payload.size)
    }

    @Test
    fun `decode com buffer incompleto devolve null`() {
        val enc = WsFrame.encode(WsFrame.OP_TEXT, "abcdefgh".toByteArray(), null)
        val buf = enc.header + enc.maskedPayload
        assertNull(WsFrame.decode(buf.copyOfRange(0, buf.size - 1)))
        assertNull(WsFrame.decode(ByteArray(1)))
    }

    @Test
    fun `sanitizeDeviceId mantem alfanumericos e limita tamanho`() {
        assertEquals("abc123-x_9", VpsRelay.sanitizeDeviceId("  abc123-x_9\n"))
        assertEquals(64, VpsRelay.sanitizeDeviceId("a".repeat(100)).length)
        assertEquals("script", VpsRelay.sanitizeDeviceId("<script>;|&"))
    }

    @Test
    fun `urls de ctrl e helper tem role device e token`() {
        val ctrl = VpsRelay.ctrlUrl("wss://r.exemplo.tech", "dev 1", "tok&2")
        assertTrue(ctrl.contains("role=ctrl"))
        assertTrue(ctrl.contains("device=dev+1"))
        assertTrue(ctrl.contains("token=tok%262"))
        val helper = VpsRelay.helperUrl("wss://r.exemplo.tech/", "d1", "Apar elho", "t1")
        assertTrue(helper.contains("role=helper"))
        assertTrue(helper.contains("name=Apar+elho"))
        assertFalse(VpsRelay.ctrlUrl("wss://r.exemplo.tech", "d", "t").contains("?role=helper"))
    }
}
