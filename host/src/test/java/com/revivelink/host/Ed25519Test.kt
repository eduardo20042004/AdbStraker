package com.revivelink.host

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * Vetores FIXOS gerados pela matemática do relé v4 e validados 30/30 contra
 * OpenSSL/cryptography (scripts/test_relay_v4.py). O teste Kotlin prova que a
 * implementação Android pura produz/verifica exatamente o mesmo resultado.
 */
class Ed25519Test {

    private fun b64(s: String): ByteArray = Base64.getDecoder().decode(s)

    // semente = bytes 0..31 (vetor fixo, não é segredo)
    private val seed = b64("AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=")
    private val pub = b64("A6EHv/POEL4dcN0Y50vAmWfk1jCbpQ1fHdyGZBJVMbg=")

    private data class Vec(val msgB64: String, val sigB64: String)

    private val vectors = listOf(
        Vec("YWRic3RyYWtlci1yZWxheS12NDpBQUFBLnRlc3Qua2V5",
            "fi/0TobA0o3vOlGAndN1Yj/UdmsfbkWNJTSr+I4qYIzDQrADLFmEoDlX0M+6Pwd4TGsdlZOYCIPRqtrtQ/t2Bg=="),
        Vec("YWRic3RyYWtlci1yZWxheS12NDo=",
            "HtRdeugajBe9f9qRaAn310ACa1tyjwyqo2lgs1V+dd+k1JCqaCkNebQ8uwIDq02xvjg5FQsGQwoXCqhbj+0DAA=="),
        Vec("bWVuc2FnZW0gY29tIGFjZW50b3Mgw6fDo8O1",
            "Gc2vEOwO9VawVfCY080pQS50+tzE7/csOA1XdgL0z4zgwGkB5+5f+qZJK2BU925tY/nJ+aJqQx8cJa7OFXYkBA==")
    )

    @Test
    fun `derivação de chave pública bate com o relé`() {
        assertArrayEquals(pub, Ed25519.pubkeyOf(seed))
    }

    @Test
    fun `verifica assinaturas do vetor fixo`() {
        for (v in vectors) {
            val msg = b64(v.msgB64)
            val sig = b64(v.sigB64)
            assertTrue("vetor ${v.msgB64.take(20)} devia verificar", Ed25519.verify(pub, msg, sig))
        }
    }

    @Test
    fun `recusa assinatura alterada, mensagem alterada e chave estranha`() {
        val v = vectors[0]
        val msg = b64(v.msgB64)
        val sig = b64(v.sigB64).copyOf()

        sig[3] = (sig[3].toInt() xor 0x40).toByte()
        assertFalse(Ed25519.verify(pub, msg, sig))

        val sigOk = b64(vectors[0].sigB64)
        assertFalse(Ed25519.verify(pub, msg + "!".toByteArray(Charsets.UTF_8), sigOk))
        assertFalse(Ed25519.verify(b64("A6EHv/POEL4dcN0Y50vAmWfk1jCbpQ1fHdyGZBJVMbA="), msg, sigOk))
        assertFalse(Ed25519.verify(pub, msg, byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `server_proof no formato do relé verifica`() {
        // assinatura do vetor 1 é sobre b"adbstraker-relay-v4:AAAA.test.key"
        // — exatamente o formato prefixo+wsKey aceito pelo Helper
        val pubB64 = "A6EHv/POEL4dcN0Y50vAmWfk1jCbpQ1fHdyGZBJVMbg="
        val sigB64 = "fi/0TobA0o3vOlGAndN1Yj/UdmsfbkWNJTSr+I4qYIzDQrADLFmEoDlX0M+6Pwd4TGsdlZOYCIPRqtrtQ/t2Bg=="
        assertTrue(Ed25519.verifyServerProof(pubB64, "AAAA.test.key", sigB64))
        assertFalse(Ed25519.verifyServerProof(pubB64, "chave.diferente", sigB64))
    }
}
