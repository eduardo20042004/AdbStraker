package com.revivelink.security

import com.revivelink.adb.AdbManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

enum class AuditSeverity(val label: String, val sortOrder: Int) {
    CRITICO("CRÍTICO", 0),
    ALTO("ALTO", 1),
    MEDIO("MÉDIO", 2),
    INFO("INFO", 3),
    OK("OK", 4)
}

data class SecurityFinding(
    val id: String,
    val title: String,
    val severity: AuditSeverity,
    val rawValue: String,
    val description: String,
    val recommendation: String
)

data class RawSecuritySnapshot(
    val deviceModel: String = "",
    val androidVersion: String = "",
    val sdkInt: Int? = null,
    val securityPatch: String = "",
    val debuggable: String = "",
    val verifiedBootState: String = "",
    val selinuxMode: String = "",
    val cryptoState: String = "",
    val adbTcpPort: String = "",
    val adbWifiEnabled: String = "",
    val adbAllowedConnectionTime: String = "",
    val installNonMarketApps: String = ""
)

data class SecurityAuditReport(
    val deviceLabel: String,
    val androidLabel: String,
    val executedAtMs: Long,
    val findings: List<SecurityFinding>
) {
    val criticalCount: Int get() = findings.count { it.severity == AuditSeverity.CRITICO }
    val highCount: Int get() = findings.count { it.severity == AuditSeverity.ALTO }
    val mediumCount: Int get() = findings.count { it.severity == AuditSeverity.MEDIO }
    val okCount: Int get() = findings.count { it.severity == AuditSeverity.OK }
    val infoCount: Int get() = findings.count { it.severity == AuditSeverity.INFO }

    /**
     * Calcula uma pontuação defensiva simples (0..100) baseada exclusivamente em achados reais.
     */
    val score: Int
        get() {
            var total = 100
            total -= criticalCount * 25
            total -= highCount * 15
            total -= mediumCount * 8
            return total.coerceIn(0, 100)
        }
}

/**
 * Auditor defensivo e somente leitura para dispositivos Android já conectados e autorizados via ADB.
 *
 * Não executa exploits, brute-force, varreduras de rede nem altera configurações do dispositivo.
 * Todos os resultados são derivados estritamente das respostas reais de `getprop`, `settings get`
 * e `getenforce`. Valores ausentes ou inacessíveis são reportados como INFO (nunca inventados).
 */
object DeviceSecurityAuditor {

    private val patchDateRegex = Regex("""^(\d{4})-(\d{2})(?:-\d{2})?$""")

    suspend fun runAudit(adbManager: AdbManager): Result<SecurityAuditReport> = withContext(Dispatchers.IO) {
        if (!adbManager.isConnected) {
            return@withContext Result.failure(
                IllegalStateException("Nenhum dispositivo autorizado conectado via ADB. Conecte primeiro para auditar.")
            )
        }

        try {
            suspend fun readProp(name: String): String {
                return adbManager.runReadOnlyCommand("getprop $name").getOrDefault("").trim()
            }

            suspend fun readSetting(namespace: String, key: String): String {
                return adbManager.runReadOnlyCommand("settings get $namespace $key").getOrDefault("").trim()
            }

            val manufacturer = readProp("ro.product.manufacturer")
            val model = readProp("ro.product.model")
            val fullModel = listOf(manufacturer, model).filter { it.isNotBlank() }.joinToString(" ").trim()
            val androidVer = readProp("ro.build.version.release")
            val sdkInt = readProp("ro.build.version.sdk").toIntOrNull()
            val selinux = adbManager.runReadOnlyCommand("getenforce").getOrDefault("").trim()

            val snapshot = RawSecuritySnapshot(
                deviceModel = fullModel,
                androidVersion = androidVer,
                sdkInt = sdkInt,
                securityPatch = readProp("ro.build.version.security_patch"),
                debuggable = readProp("ro.debuggable"),
                verifiedBootState = readProp("ro.boot.verifiedbootstate"),
                selinuxMode = selinux,
                cryptoState = readProp("ro.crypto.state"),
                adbTcpPort = readProp("service.adb.tcp.port"),
                adbWifiEnabled = readSetting("global", "adb_wifi_enabled"),
                adbAllowedConnectionTime = readSetting("global", "adb_allowed_connection_time"),
                installNonMarketApps = readSetting("secure", "install_non_market_apps")
                    .ifBlank { readSetting("global", "install_non_market_apps") }
            )

            val cal = Calendar.getInstance()
            val report = evaluateAuditSnapshot(
                snapshot = snapshot,
                referenceYear = cal.get(Calendar.YEAR),
                referenceMonth = cal.get(Calendar.MONTH) + 1,
                executedAtMs = System.currentTimeMillis()
            )
            Result.success(report)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Função pura e testável que avalia os valores reais coletados sem gerar falsos positivos.
     */
    fun evaluateAuditSnapshot(
        snapshot: RawSecuritySnapshot,
        referenceYear: Int = 2026,
        referenceMonth: Int = 12,
        executedAtMs: Long = System.currentTimeMillis()
    ): SecurityAuditReport {
        val findings = mutableListOf<SecurityFinding>()

        // 1. Patch de segurança Android
        val patchRaw = snapshot.securityPatch.trim()
        val patchMatch = patchDateRegex.matchEntire(patchRaw)
        if (patchMatch == null) {
            findings.add(
                SecurityFinding(
                    id = "security_patch",
                    title = "Patch de Segurança",
                    severity = AuditSeverity.INFO,
                    rawValue = patchRaw.ifBlank { "(indisponível)" },
                    description = "Não foi possível ler a data do patch de segurança deste dispositivo.",
                    recommendation = "Verifique manualmente em Configurações > Sobre o telefone > Atualização de segurança."
                )
            )
        } else {
            val year = patchMatch.groupValues[1].toInt()
            val month = patchMatch.groupValues[2].toInt()
            val monthsOld = ((referenceYear - year) * 12) + (referenceMonth - month)
            val (sev, desc, rec) = when {
                monthsOld >= 18 -> Triple(
                    AuditSeverity.ALTO,
                    "Patch de segurança com aproximadamente $monthsOld meses de atraso ($patchRaw), possivelmente exposto a falhas já corrigidas.",
                    "Verifique se há atualizações oficiais do fabricante ou avalie medidas compensatórias."
                )
                monthsOld >= 6 -> Triple(
                    AuditSeverity.MEDIO,
                    "Patch de segurança com cerca de $monthsOld meses ($patchRaw).",
                    "Procure instalar as atualizações de sistema mais recentes do fabricante."
                )
                else -> Triple(
                    AuditSeverity.OK,
                    "Patch de segurança recente ($patchRaw).",
                    "Mantenha as atualizações automáticas de segurança ativadas."
                )
            }
            findings.add(SecurityFinding("security_patch", "Patch de Segurança", sev, patchRaw, desc, rec))
        }

        // 2. Build debuggable (ro.debuggable)
        val debugRaw = snapshot.debuggable.trim()
        findings.add(
            when (debugRaw) {
                "1" -> SecurityFinding(
                    id = "ro_debuggable",
                    title = "Sistema em Modo Debuggable",
                    severity = AuditSeverity.CRITICO,
                    rawValue = "ro.debuggable = 1",
                    description = "O sistema foi compilado como debuggable, permitindo inspeção privilegiada e maior superfície de ataque.",
                    recommendation = "Em aparelhos de produção, utilize sempre firmware oficial 'user' com ro.debuggable=0."
                )
                "0" -> SecurityFinding(
                    id = "ro_debuggable",
                    title = "Sistema em Modo Debuggable",
                    severity = AuditSeverity.OK,
                    rawValue = "ro.debuggable = 0",
                    description = "Firmware de produção padrão (não debuggable).",
                    recommendation = "Nenhuma ação necessária."
                )
                else -> SecurityFinding(
                    id = "ro_debuggable",
                    title = "Sistema em Modo Debuggable",
                    severity = AuditSeverity.INFO,
                    rawValue = debugRaw.ifBlank { "(indisponível)" },
                    description = "Propriedade ro.debuggable não retornou valor válido.",
                    recommendation = "Confirme se a sessão ADB possui permissão para ler propriedades do sistema."
                )
            }
        )

        // 3. Verified Boot / Bootloader
        val bootRaw = snapshot.verifiedBootState.trim().lowercase()
        findings.add(
            when (bootRaw) {
                "orange" -> SecurityFinding(
                    id = "verified_boot",
                    title = "Bootloader Desbloqueado",
                    severity = AuditSeverity.ALTO,
                    rawValue = "ro.boot.verifiedbootstate = orange",
                    description = "O bootloader está desbloqueado (estado orange), permitindo inicialização de imagens não assinadas pelo fabricante.",
                    recommendation = "Se não for um aparelho de laboratório, bloqueie novamente o bootloader após restaurar o firmware oficial."
                )
                "yellow" -> SecurityFinding(
                    id = "verified_boot",
                    title = "Verified Boot com Chave Personalizada",
                    severity = AuditSeverity.MEDIO,
                    rawValue = "ro.boot.verifiedbootstate = yellow",
                    description = "O sistema inicializa com chave de verificação personalizada (ROM alternativa assinada).",
                    recommendation = "Confirme se a ROM e a chave de assinatura são confiáveis e auditadas."
                )
                "red" -> SecurityFinding(
                    id = "verified_boot",
                    title = "Falha de Integridade no Boot",
                    severity = AuditSeverity.CRITICO,
                    rawValue = "ro.boot.verifiedbootstate = red",
                    description = "O Android Verified Boot reportou estado 'red' (integridade comprometida ou imagem corrompida).",
                    recommendation = "Reinstale imediatamente o firmware oficial assinado do fabricante."
                )
                "green" -> SecurityFinding(
                    id = "verified_boot",
                    title = "Integridade do Boot (Verified Boot)",
                    severity = AuditSeverity.OK,
                    rawValue = "ro.boot.verifiedbootstate = green",
                    description = "Bootloader bloqueado e imagem oficial verificada.",
                    recommendation = "Nenhuma ação necessária."
                )
                else -> SecurityFinding(
                    id = "verified_boot",
                    title = "Integridade do Boot (Verified Boot)",
                    severity = AuditSeverity.INFO,
                    rawValue = bootRaw.ifBlank { "(indisponível)" },
                    description = "O dispositivo não expôs ro.boot.verifiedbootstate via shell ADB.",
                    recommendation = "Sem confirmação automática; verifique nas opções de desenvolvedor (Desbloqueio OEM)."
                )
            }
        )

        // 4. SELinux
        val selinuxRaw = snapshot.selinuxMode.trim()
        findings.add(
            when {
                selinuxRaw.equals("Enforcing", ignoreCase = true) -> SecurityFinding(
                    id = "selinux",
                    title = "Modo SELinux",
                    severity = AuditSeverity.OK,
                    rawValue = "getenforce = Enforcing",
                    description = "O controle obrigatório de acesso (SELinux) está ativo e impondo políticas.",
                    recommendation = "Nenhuma ação necessária."
                )
                selinuxRaw.equals("Permissive", ignoreCase = true) -> SecurityFinding(
                    id = "selinux",
                    title = "SELinux em Modo Permissive",
                    severity = AuditSeverity.CRITICO,
                    rawValue = "getenforce = Permissive",
                    description = "As políticas do SELinux apenas registram violações sem bloqueá-las, enfraquecendo o isolamento de processos.",
                    recommendation = "Restaure o modo Enforcing ou use firmware oficial em dispositivos de produção."
                )
                selinuxRaw.equals("Disabled", ignoreCase = true) -> SecurityFinding(
                    id = "selinux",
                    title = "SELinux Desativado",
                    severity = AuditSeverity.CRITICO,
                    rawValue = "getenforce = Disabled",
                    description = "SELinux está completamente desativado no kernel.",
                    recommendation = "Evite usar este aparelho para dados sensíveis até restaurar o firmware oficial."
                )
                else -> SecurityFinding(
                    id = "selinux",
                    title = "Modo SELinux",
                    severity = AuditSeverity.INFO,
                    rawValue = selinuxRaw.ifBlank { "(indisponível)" },
                    description = "Não foi possível obter a resposta de getenforce.",
                    recommendation = "Verifique se o comando está restrito nesta versão do Android."
                )
            }
        )

        // 5. Criptografia de armazenamento
        val cryptoRaw = snapshot.cryptoState.trim().lowercase()
        findings.add(
            when (cryptoRaw) {
                "encrypted" -> SecurityFinding(
                    id = "storage_crypto",
                    title = "Criptografia de Armazenamento",
                    severity = AuditSeverity.OK,
                    rawValue = "ro.crypto.state = encrypted",
                    description = "O armazenamento interno está criptografado.",
                    recommendation = "Use um bloqueio de tela forte (PIN longo ou senha)."
                )
                "unencrypted", "unsupported" -> SecurityFinding(
                    id = "storage_crypto",
                    title = "Armazenamento Não Criptografado",
                    severity = AuditSeverity.ALTO,
                    rawValue = "ro.crypto.state = $cryptoRaw",
                    description = "Os dados em disco podem ficar legíveis caso o aparelho seja acessado fisicamente.",
                    recommendation = "Ative a criptografia do dispositivo nas configurações de segurança."
                )
                else -> SecurityFinding(
                    id = "storage_crypto",
                    title = "Criptografia de Armazenamento",
                    severity = AuditSeverity.INFO,
                    rawValue = cryptoRaw.ifBlank { "(indisponível)" },
                    description = "Estado de criptografia não informado por ro.crypto.state.",
                    recommendation = "Confirme em Configurações > Segurança > Criptografia."
                )
            }
        )

        // 6. Porta ADB TCP/IP aberta sem TLS (adb tcpip 5555)
        val tcpRaw = snapshot.adbTcpPort.trim()
        val tcpPort = tcpRaw.toIntOrNull()
        findings.add(
            when {
                tcpPort != null && tcpPort > 0 -> SecurityFinding(
                    id = "adb_tcp_port",
                    title = "Porta ADB TCP/IP Aberta",
                    severity = AuditSeverity.ALTO,
                    rawValue = "service.adb.tcp.port = $tcpPort",
                    description = "O daemon ADB está escutando na porta TCP $tcpPort sem o túnel TLS da depuração sem fio moderna. Qualquer host na mesma rede pode tentar iniciar handshake ADB.",
                    recommendation = "Após concluir o uso, desative a depuração ou reinicie o aparelho para fechar a porta TCP $tcpPort."
                )
                tcpRaw == "0" || tcpRaw == "-1" || tcpRaw.isBlank() -> SecurityFinding(
                    id = "adb_tcp_port",
                    title = "Porta ADB TCP/IP Legada",
                    severity = AuditSeverity.OK,
                    rawValue = if (tcpRaw.isBlank()) "não definida" else "service.adb.tcp.port = $tcpRaw",
                    description = "Nenhuma porta ADB TCP/IP legada aberta no momento.",
                    recommendation = "Mantenha desativada quando não estiver em manutenção."
                )
                else -> SecurityFinding(
                    id = "adb_tcp_port",
                    title = "Porta ADB TCP/IP Legada",
                    severity = AuditSeverity.INFO,
                    rawValue = tcpRaw,
                    description = "Valor incomum retornado em service.adb.tcp.port.",
                    recommendation = "Revise as opções de desenvolvedor."
                )
            }
        )

        // 7. Depuração sem fio ativa (adb_wifi_enabled)
        val wifiAdbRaw = snapshot.adbWifiEnabled.trim()
        findings.add(
            when (wifiAdbRaw) {
                "1" -> SecurityFinding(
                    id = "adb_wifi_enabled",
                    title = "Depuração sem Fio Ativa",
                    severity = AuditSeverity.MEDIO,
                    rawValue = "adb_wifi_enabled = 1",
                    description = "A depuração sem fio (TLS) está habilitada. Em redes Wi-Fi públicas ou compartilhadas isso aumenta a superfície de exposição.",
                    recommendation = "Desative a Depuração sem fio quando não estiver usando e revogue computadores/apps antigos."
                )
                "0", "null" -> SecurityFinding(
                    id = "adb_wifi_enabled",
                    title = "Depuração sem Fio",
                    severity = AuditSeverity.OK,
                    rawValue = "adb_wifi_enabled = $wifiAdbRaw",
                    description = "A depuração sem fio moderna está desativada.",
                    recommendation = "Ative apenas em redes confiáveis."
                )
                else -> SecurityFinding(
                    id = "adb_wifi_enabled",
                    title = "Depuração sem Fio",
                    severity = AuditSeverity.INFO,
                    rawValue = wifiAdbRaw.ifBlank { "(indisponível)" },
                    description = "Não foi possível ler settings global adb_wifi_enabled (normal em Android < 11).",
                    recommendation = "Verifique manualmente nas Opções de Desenvolvedor."
                )
            }
        )

        // 8. Tempo limite de revogação de chaves ADB
        val adbTimeRaw = snapshot.adbAllowedConnectionTime.trim()
        findings.add(
            when (adbTimeRaw) {
                "0" -> SecurityFinding(
                    id = "adb_timeout",
                    title = "Expiração de Autorização ADB Desativada",
                    severity = AuditSeverity.MEDIO,
                    rawValue = "adb_allowed_connection_time = 0",
                    description = "Autorizações ADB não expiram automaticamente (timeout de 7 dias desabilitado).",
                    recommendation = "Revogue autorizações ADB periodicamente nas Opções de Desenvolvedor ou restaure o timeout padrão."
                )
                "" -> SecurityFinding(
                    id = "adb_timeout",
                    title = "Expiração de Autorização ADB",
                    severity = AuditSeverity.INFO,
                    rawValue = "(indisponível)",
                    description = "Não foi possível ler adb_allowed_connection_time.",
                    recommendation = "Revise periodicamente a lista de autorizações ADB."
                )
                "null" -> SecurityFinding(
                    id = "adb_timeout",
                    title = "Expiração de Autorização ADB",
                    severity = AuditSeverity.OK,
                    rawValue = "padrão do sistema (7 dias)",
                    description = "O dispositivo usa o tempo limite padrão do Android para expirar chaves ADB inativas.",
                    recommendation = "Nenhuma ação necessária."
                )
                else -> SecurityFinding(
                    id = "adb_timeout",
                    title = "Expiração de Autorização ADB",
                    severity = AuditSeverity.OK,
                    rawValue = "adb_allowed_connection_time = $adbTimeRaw ms",
                    description = "Tempo limite configurado para autorizações ADB.",
                    recommendation = "Nenhuma ação necessária."
                )
            }
        )

        // 9. Fontes desconhecidas (configuração legado)
        val unknownSrcRaw = snapshot.installNonMarketApps.trim()
        findings.add(
            when (unknownSrcRaw) {
                "1" -> SecurityFinding(
                    id = "unknown_sources",
                    title = "Fontes Desconhecidas (Legado)",
                    severity = AuditSeverity.MEDIO,
                    rawValue = "install_non_market_apps = 1",
                    description = "A permissão global legada de instalação fora da loja está ativa.",
                    recommendation = "Revogue instalações de apps desconhecidos em Configurações > Acesso especial de apps."
                )
                "0" -> SecurityFinding(
                    id = "unknown_sources",
                    title = "Fontes Desconhecidas (Legado)",
                    severity = AuditSeverity.OK,
                    rawValue = "install_non_market_apps = 0",
                    description = "Instalação global legada de APKs desconhecidos está bloqueada.",
                    recommendation = "No Android 8+, revise também a permissão por aplicativo."
                )
                else -> SecurityFinding(
                    id = "unknown_sources",
                    title = "Fontes Desconhecidas (Legado)",
                    severity = AuditSeverity.INFO,
                    rawValue = unknownSrcRaw.ifBlank { "(indisponível)" },
                    description = "No Android 8+, o controle é feito por aplicativo e a flag global pode estar ausente ('null').",
                    recommendation = "Revise 'Instalar apps desconhecidos' por aplicativo nas configurações."
                )
            }
        )

        // 10. Versão do SDK Android
        val sdk = snapshot.sdkInt
        findings.add(
            when {
                sdk == null -> SecurityFinding(
                    id = "sdk_level",
                    title = "Nível de API do Android",
                    severity = AuditSeverity.INFO,
                    rawValue = "(indisponível)",
                    description = "Não foi possível ler ro.build.version.sdk.",
                    recommendation = "Verifique a versão do Android nas configurações do aparelho."
                )
                sdk < 29 -> SecurityFinding(
                    id = "sdk_level",
                    title = "Versão do Android sem Suporte Ativo",
                    severity = AuditSeverity.ALTO,
                    rawValue = "API $sdk (Android ${snapshot.androidVersion.ifBlank { "?" }})",
                    description = "Versões anteriores ao Android 10 não recebem mais correções regulares de segurança do Google.",
                    recommendation = "Evite armazenar dados sensíveis ou usar redes públicas sem proteção adicional."
                )
                sdk < 32 -> SecurityFinding(
                    id = "sdk_level",
                    title = "Versão do Android Antiga",
                    severity = AuditSeverity.MEDIO,
                    rawValue = "API $sdk (Android ${snapshot.androidVersion.ifBlank { "?" }})",
                    description = "Este sistema pode ter suporte reduzido a patches recentes de segurança.",
                    recommendation = "Avalie atualizar o dispositivo se houver suporte oficial disponível."
                )
                else -> SecurityFinding(
                    id = "sdk_level",
                    title = "Nível de API do Android",
                    severity = AuditSeverity.OK,
                    rawValue = "API $sdk (Android ${snapshot.androidVersion.ifBlank { "?" }})",
                    description = "Versão moderna do Android com proteções atuais de plataforma.",
                    recommendation = "Mantenha sempre atualizado."
                )
            }
        )

        val sorted = findings.sortedBy { it.severity.sortOrder }
        val deviceLabel = snapshot.deviceModel.ifBlank { "Dispositivo ADB autorizado" }
        val androidLabel = buildString {
            if (snapshot.androidVersion.isNotBlank()) append("Android ${snapshot.androidVersion}")
            if (sdk != null) {
                if (isNotEmpty()) append(" · ")
                append("API $sdk")
            }
            if (isEmpty()) append("Android (versão não informada)")
        }

        return SecurityAuditReport(
            deviceLabel = deviceLabel,
            androidLabel = androidLabel,
            executedAtMs = executedAtMs,
            findings = sorted
        )
    }
}
