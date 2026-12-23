package com.revivelink

import com.revivelink.data.AppLogBuffer
import com.revivelink.data.RecordedFileItem
import com.revivelink.provisioning.CompanionProvisioner
import com.revivelink.security.AuditSeverity
import com.revivelink.security.DeviceSecurityAuditor
import com.revivelink.security.RawSecuritySnapshot
import com.revivelink.ui.DefaultQualityPresets
import com.revivelink.ui.theme.AppThemePreset
import com.revivelink.ui.theme.paletteFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class AdbStrakerCoreTest {

    @Before
    fun setUp() {
        AppLogBuffer.clear()
    }

    @Test
    fun themePresets_resolveByIdAndFallbackToSoftLight() {
        assertEquals(AppThemePreset.SOFT_LIGHT, AppThemePreset.fromId("soft_light"))
        assertEquals(AppThemePreset.OBSIDIAN_DARK, AppThemePreset.fromId("obsidian_dark"))
        assertEquals(AppThemePreset.OCEAN_MIDNIGHT, AppThemePreset.fromId("ocean_midnight"))
        assertEquals(AppThemePreset.MINT_SOFT, AppThemePreset.fromId("mint_soft"))
        assertEquals(AppThemePreset.SOFT_LIGHT, AppThemePreset.fromId(null))
        assertEquals(AppThemePreset.SOFT_LIGHT, AppThemePreset.fromId("tema_inexistente"))

        assertFalse(paletteFor(AppThemePreset.SOFT_LIGHT).isDark)
        assertTrue(paletteFor(AppThemePreset.OBSIDIAN_DARK).isDark)
        assertTrue(paletteFor(AppThemePreset.OCEAN_MIDNIGHT).isDark)
        assertFalse(paletteFor(AppThemePreset.MINT_SOFT).isDark)
    }

    @Test
    fun securityAudit_hardenedSnapshotScores100WithNoRisks() {
        val snapshot = RawSecuritySnapshot(
            deviceModel = "Google Pixel 9",
            androidVersion = "16",
            sdkInt = 36,
            securityPatch = "2026-11-05",
            debuggable = "0",
            verifiedBootState = "green",
            selinuxMode = "Enforcing",
            cryptoState = "encrypted",
            adbTcpPort = "0",
            adbWifiEnabled = "0",
            adbAllowedConnectionTime = "604800000",
            installNonMarketApps = "0"
        )

        val report = DeviceSecurityAuditor.evaluateAuditSnapshot(
            snapshot = snapshot,
            referenceYear = 2026,
            referenceMonth = 12,
            executedAtMs = 1_700_000_000_000L
        )

        assertEquals("Google Pixel 9", report.deviceLabel)
        assertEquals("Android 16 · API 36", report.androidLabel)
        assertEquals(100, report.score)
        assertEquals(0, report.criticalCount)
        assertEquals(0, report.highCount)
        assertEquals(0, report.mediumCount)
        assertEquals(10, report.okCount)
        assertEquals(0, report.infoCount)
    }

    @Test
    fun securityAudit_vulnerableSnapshotDetectsAllRealFindingsAndSortsBySeverity() {
        val snapshot = RawSecuritySnapshot(
            deviceModel = "Lab Device",
            androidVersion = "8.1",
            sdkInt = 27,
            securityPatch = "2023-01-01",
            debuggable = "1",
            verifiedBootState = "orange",
            selinuxMode = "Permissive",
            cryptoState = "unencrypted",
            adbTcpPort = "5555",
            adbWifiEnabled = "1",
            adbAllowedConnectionTime = "0",
            installNonMarketApps = "1"
        )

        val report = DeviceSecurityAuditor.evaluateAuditSnapshot(
            snapshot = snapshot,
            referenceYear = 2026,
            referenceMonth = 12,
            executedAtMs = 1_700_000_000_000L
        )

        assertEquals(2, report.criticalCount) // ro.debuggable=1 + SELinux Permissive
        assertEquals(5, report.highCount)     // patch, bootloader, crypto, tcpip 5555, sdk<29
        assertEquals(3, report.mediumCount)   // adb_wifi, timeout=0, unknown_sources
        assertEquals(0, report.okCount)
        assertEquals(0, report.score)         // clamped at 0

        val orderValues = report.findings.map { it.severity.sortOrder }
        assertEquals(orderValues.sorted(), orderValues)
        assertEquals(AuditSeverity.CRITICO, report.findings.first().severity)
    }

    @Test
    fun securityAudit_emptySnapshotReportsInfoWithoutFabricatingBreaches() {
        val report = DeviceSecurityAuditor.evaluateAuditSnapshot(
            snapshot = RawSecuritySnapshot(),
            referenceYear = 2026,
            referenceMonth = 12,
            executedAtMs = 1_700_000_000_000L
        )

        assertEquals(100, report.score)
        assertEquals(0, report.criticalCount)
        assertEquals(0, report.highCount)
        assertEquals(0, report.mediumCount)
        assertEquals(9, report.infoCount)
        assertEquals(1, report.okCount) // adb_tcp_port vazio => nenhuma porta TCP legada aberta
        assertEquals("Dispositivo ADB autorizado", report.deviceLabel)
    }

    @Test
    fun logBuffer_capsAt120AndFormatsExport() {
        repeat(150) { idx ->
            AppLogBuffer.add("TESTE", "Evento $idx", isError = idx == 149)
        }

        val entries = AppLogBuffer.entries.value
        assertEquals(120, entries.size)
        assertEquals("Evento 30", entries.first().message)
        assertEquals("Evento 149", entries.last().message)
        assertTrue(entries.last().isError)

        val exported = AppLogBuffer.exportText()
        assertTrue(exported.contains("INF/TESTE: Evento 30"))
        assertTrue(exported.contains("ERR/TESTE: Evento 149"))

        AppLogBuffer.clear()
        assertTrue(AppLogBuffer.entries.value.isEmpty())
    }

    @Test
    fun recordedFileItem_formatsBytesKbAndMb() {
        val dummy = File("teste.mp4")
        val bytesItem = RecordedFileItem(dummy, "a.mp4", 512L, 0L, true)
        val kbItem = RecordedFileItem(dummy, "b.mp4", 2048L, 0L, true)
        val mbItem = RecordedFileItem(dummy, "c.mp4", 3L * 1024L * 1024L, 0L, true)

        assertEquals("512 B", bytesItem.formattedSize)
        assertTrue(kbItem.formattedSize.endsWith("KB"))
        assertTrue(mbItem.formattedSize.endsWith("MB"))
    }

    @Test
    fun qualityPresets_areNonEmptyAndPositive() {
        assertTrue(DefaultQualityPresets.isNotEmpty())
        DefaultQualityPresets.forEach { preset ->
            assertTrue(preset.title.isNotBlank())
            assertTrue(preset.maxSize > 0)
            assertTrue(preset.bitRate > 0)
            assertTrue(preset.maxFps > 0)
        }
    }

    @Test
    fun companionProvisioner_validatesPackageAndApkFileNames() {
        assertTrue(CompanionProvisioner.isValidPackageName("com.revivelink.host"))
        assertFalse(CompanionProvisioner.isValidPackageName("com.revivelink; rm -rf /"))
        assertFalse(CompanionProvisioner.isValidPackageName("sem_ponto"))

        assertTrue(CompanionProvisioner.isValidApkFileName("adbstraker-helper.apk"))
        assertTrue(CompanionProvisioner.isValidApkFileName("AppTeste.APK"))
        assertFalse(CompanionProvisioner.isValidApkFileName("../malicioso.apk"))
        assertFalse(CompanionProvisioner.isValidApkFileName("script.sh"))
        assertFalse(CompanionProvisioner.isValidApkFileName("pasta/app.apk"))
    }

    @Test
    fun companionProvisioner_buildsSafeCommandsAndHandlesApiLevels() {
        val installCmd = CompanionProvisioner.buildInstallCommand("/data/local/tmp/adbstraker_install_1.apk")
        assertEquals("pm install -r -g \"/data/local/tmp/adbstraker_install_1.apk\"", installCmd)

        val api30Cmds = CompanionProvisioner.buildGrantCommands("com.revivelink.host", 30)
        assertTrue(api30Cmds.any { it.contains("WRITE_SECURE_SETTINGS") })
        assertTrue(api30Cmds.any { it.contains("deviceidle whitelist +com.revivelink.host") })
        assertFalse(api30Cmds.any { it.contains("POST_NOTIFICATIONS") })

        val api34Cmds = CompanionProvisioner.buildGrantCommands("com.revivelink.host", 34)
        assertTrue(api34Cmds.any { it.contains("POST_NOTIFICATIONS") })
    }

    @Test
    fun companionProvisioner_parsesInstallSuccessAndFriendlyErrors() {
        assertTrue(CompanionProvisioner.isInstallSuccess("Performing Streamed Install\nSuccess", 0))
        assertFalse(CompanionProvisioner.isInstallSuccess("Failure [INSTALL_FAILED_USER_RESTRICTED]", 1))
        assertFalse(CompanionProvisioner.isInstallSuccess("Failure [INSTALL_FAILED_INVALID_APK]", 0))

        assertTrue(
            CompanionProvisioner.friendlyInstallError("INSTALL_FAILED_USER_RESTRICTED")
                .contains("Instalar via USB")
        )
        assertTrue(
            CompanionProvisioner.friendlyInstallError("INSTALL_FAILED_UPDATE_INCOMPATIBLE")
                .contains("assinatura diferente")
        )
        assertTrue(
            CompanionProvisioner.friendlyInstallError("device unauthorized")
                .contains("mouse USB OTG")
        )
    }
}
