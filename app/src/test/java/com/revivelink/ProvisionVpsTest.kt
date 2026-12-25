package com.revivelink

import com.revivelink.provisioning.CompanionProvisioner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProvisionVpsTest {

    @Test
    fun `deviceId aceita apenas hex seguro do android_id`() {
        // android_id vem de `settings get secure android_id` — hex de 16 dígitos
        val raw = "\n  9c2c7d4b8a1f3e02  \n"
        assertEquals("9c2c7d4b8a1f3e02", CompanionProvisioner.sanitizeAndroidId(raw))
        assertEquals("", CompanionProvisioner.sanitizeAndroidId("root@device:~# "))
    }

    @Test
    fun `buildInstallCommand continua exigindo caminho seguro`() {
        val cmd = CompanionProvisioner.buildInstallCommand("/data/local/tmp/a.apk")
        assertTrue(cmd.contains("pm install -r -g"))
        try {
            CompanionProvisioner.buildInstallCommand("/etc/passwd.apk")
            assertFalse("caminho fora de /data/local/tmp deve falhar", true)
        } catch (_: Exception) {
        }
    }

    @Test
    fun `buildGrantCommands inclui write secure settings`() {
        val cmds = CompanionProvisioner.buildGrantCommands("com.revivelink.host", 33)
        assertTrue(cmds.any { it.contains("WRITE_SECURE_SETTINGS") })
        assertTrue(cmds.any { it.contains("deviceidle whitelist +com.revivelink.host") })
    }
}
