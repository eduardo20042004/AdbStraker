package com.revivelink.security

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Verificação ed25519 em Kotlin puro (só BigInteger — funciona em qualquer
 * API Level). Usada para validar o «server_proof» do AdbStraker Relay v4:
 * o relé assina b"adbstraker-relay-v4:" + Sec-WebSocket-Key com a chave
 * privada; o Helper/AP verificam com a chave pública EMBUTIDA no APK
 * (mecanismo de key pinning estudado do RustDesk — ver ESTUDO-RUSTDESK.md).
 * Matemática idêntica à do relé (validada 30/30 contra OpenSSL).
 */
object Ed25519 {

    private val P = BigInteger.TWO.pow(255).subtract(BigInteger.valueOf(19))
    private val L = BigInteger.TWO.pow(252)
        .add(BigInteger("27742317777372353535851937790883648493"))
    private val D: BigInteger
    private val I: BigInteger
    private val BY: BigInteger
    private val BX: BigInteger
    private val SIGN_PREFIX = "adbstraker-relay-v4:".toByteArray(Charsets.US_ASCII)

    private class Pt(val x: BigInteger, val y: BigInteger, val z: BigInteger, val t: BigInteger)

    private val IDENT = Pt(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)

    init {
        val dNum = BigInteger.valueOf(-121665)
        val dDen = BigInteger.valueOf(121666)
        D = dNum.multiply(dDen.modPow(P.subtract(BigInteger.TWO), P)).mod(P)
        I = BigInteger.TWO.modPow(P.subtract(BigInteger.ONE).divide(BigInteger.valueOf(4)), P)
        BY = BigInteger.valueOf(4)
            .multiply(BigInteger.valueOf(5).modPow(P.subtract(BigInteger.TWO), P)).mod(P)
        BX = xrecover(BY)
    }

    private fun inv(x: BigInteger): BigInteger = x.modPow(P.subtract(BigInteger.TWO), P)

    private fun xrecover(y: BigInteger): BigInteger {
        val xx = (y.multiply(y).subtract(BigInteger.ONE))
            .multiply(inv(D.multiply(y).multiply(y).add(BigInteger.ONE))).mod(P)
        var x = xx.modPow(P.add(BigInteger.valueOf(3)).divide(BigInteger.valueOf(8)), P)
        if (x.multiply(x).subtract(xx).mod(P) != BigInteger.ZERO) {
            x = x.multiply(I).mod(P)
        }
        // mesma convenção do relé (e do ed25519 de referência): raiz PAR; o
        // sign-bit da codificação é aplicado por quem decompõe o ponto
        if (x.testBit(0)) x = P.subtract(x)
        return x
    }

    private fun add(p1: Pt, p2: Pt): Pt {
        val a = p1.y.subtract(p1.x).multiply(p2.y.subtract(p2.x)).mod(P)
        val b = p1.y.add(p1.x).multiply(p2.y.add(p2.x)).mod(P)
        val c = p1.t.multiply(BigInteger.TWO).multiply(D).multiply(p2.t).mod(P)
        val dd = p1.z.multiply(BigInteger.TWO).multiply(p2.z).mod(P)
        val e = b.subtract(a)
        val f = dd.subtract(c)
        val g = dd.add(c)
        val h = b.add(a)
        return Pt(e.multiply(f).mod(P), g.multiply(h).mod(P), f.multiply(g).mod(P),
            e.multiply(h).mod(P))
    }

    private fun mul(p: Pt, e: BigInteger): Pt {
        var q = IDENT
        var base = p
        var k = e
        while (k.signum() > 0) {
            if (k.testBit(0)) q = add(q, base)
            base = add(base, base)
            k = k.shiftRight(1)
        }
        return q
    }

    private fun compress(p: Pt): ByteArray {
        val zi = inv(p.z)
        val x = p.x.multiply(zi).mod(P)
        val y = p.y.multiply(zi).mod(P)
        val out = ByteArray(32)
        val yb = toLittle(y)
        System.arraycopy(yb, 0, out, 0, 32)
        if (x.testBit(0)) out[31] = (out[31].toInt() or 0x80).toByte()
        return out
    }

    private fun toLittle(v: BigInteger): ByteArray {
        val b = v.toByteArray()
        // toByteArray é big-endian com bit de sinal possível — normaliza p/ 32B LE
        val be = if (b.size > 32) b.copyOfRange(b.size - 32, b.size) else {
            val tmp = ByteArray(32)
            System.arraycopy(b, 0, tmp, 32 - b.size, b.size)
            tmp
        }
        val le = ByteArray(32)
        for (i in 0 until 32) le[i] = be[31 - i]
        if (v.signum() < 0) throw IllegalArgumentException("valor negativo")
        return le
    }

    /** Inteiro little-endian de QUALQUER tamanho (o hram do ed25519 é um
     *  SHA-512 de 64 bytes interpretado em little-endian — cortar para 32
     *  bytes tornava toda verificação falsa). */
    private fun fromLittle(b: ByteArray): BigInteger {
        val be = ByteArray(b.size)
        for (i in b.indices) be[i] = b[b.size - 1 - i]
        return BigInteger(1, be)
    }

    private fun decompress(s: ByteArray): Pt? {
        if (s.size != 32) return null
        val le = fromLittle(s)
        val sign = le.testBit(255)
        val y = le.clearBit(255)
        if (y >= P) return null
        var x = xrecover(y)
        if (x.testBit(0) != sign) x = P.subtract(x)
        val p = Pt(x, y, BigInteger.ONE, x.multiply(y).mod(P))
        val xn = p.x.multiply(p.x)
        val yn = p.y.multiply(p.y)
        if (xn.negate().add(yn).subtract(BigInteger.ONE)
                .subtract(D.multiply(xn).multiply(yn)).mod(P) != BigInteger.ZERO
        ) return null
        return p
    }

    fun pubkeyOf(seed: ByteArray): ByteArray {
        require(seed.size == 32) { "semente ed25519 deve ter 32 bytes" }
        val h = sha512(seed)
        var a = fromLittle(h.copyOfRange(0, 32))
        a = a.and(BigInteger.TWO.pow(254).subtract(BigInteger.valueOf(8)))
        a = a.setBit(254)
        return compress(mul(basePoint(), a))
    }

    private fun basePoint(): Pt = Pt(BX.mod(P), BY, BigInteger.ONE, BX.multiply(BY).mod(P))

    fun verify(pub: ByteArray, msg: ByteArray, sig: ByteArray): Boolean {
        if (pub.size != 32 || sig.size != 64) return false
        val a = decompress(pub) ?: return false
        val r = decompress(sig.copyOfRange(0, 32)) ?: return false
        val s = fromLittle(sig.copyOfRange(32, 64))
        if (s >= L) return false
        val digest = sha512(sig.copyOfRange(0, 32) + pub + msg)
        val h = fromLittle(digest).mod(L)
        val left = mul(basePoint(), s)
        val right = add(r, mul(a, h))
        return compress(left).contentEquals(compress(right))
    }

    /** Verifica o server_proof do relé v4 sobre a Sec-WebSocket-Key do cliente. */
    fun verifyServerProof(relayPubB64: String, wsKey: String, sigB64: String): Boolean {
        return try {
            val pub = java.util.Base64.getDecoder().decode(relayPubB64)
            val sig = java.util.Base64.getDecoder().decode(sigB64)
            verify(pub, SIGN_PREFIX + wsKey.toByteArray(Charsets.US_ASCII), sig)
        } catch (_: Throwable) {
            false
        }
    }

    private fun sha512(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-512").digest(data)
}
