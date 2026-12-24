package com.revivelink.tailscale

import java.security.MessageDigest

/**
 * Access gate for the Tailscale section: the first time someone opens the
 * Tailscale screen they must enter the access key configured at build time.
 * The plain password is never stored in source — only its SHA-256 hash.
 */
object TailscaleGate {

    // SHA-256 of the configured access password (kept hashed, not plaintext)
    private const val PASS_HASH = "483029d526219f816e8e8f6a9de07b422633dba180ffc26faac22862a017519f"

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verify(password: String): Boolean {
        return sha256Hex(password.trim()).equals(PASS_HASH, ignoreCase = true)
    }
}
