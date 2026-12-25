package com.revivelink.provisioning

import android.content.Context
import com.revivelink.adb.AdbManager
import com.revivelink.data.AppLogBuffer
import com.revivelink.usb.UsbAdbManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class DeployTransport(val label: String) {
    USB_OTG("USB OTG"),
    WIFI_ADB("Wi-Fi ADB")
}

data class ProvisionReport(
    val success: Boolean,
    val transport: DeployTransport,
    val title: String,
    val details: List<String>,
    val detectedWifiIp: String? = null,
    val tcpIpEnabled: Boolean = false,
    val deviceId: String? = null
)

object CompanionProvisioner {
    private const val TAG = "CompanionProvisioner"
    const val COMPANION_PACKAGE = "com.revivelink.host"
    const val COMPANION_ASSET_NAME = "adbstraker-helper.apk"
    const val COMPANION_SERVICE = "com.revivelink.host/.HostService"
    const val COMPANION_ACTIVITY = "com.revivelink.host/.HeadlessTriggerActivity"
    const val MAX_APK_BYTES = 120L * 1024L * 1024L

    private val packageNameRegex = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$""")

    fun isValidPackageName(pkg: String): Boolean {
        return pkg.length in 3..150 && packageNameRegex.matches(pkg)
    }

    fun isValidApkFileName(name: String): Boolean {
        val clean = name.trim()
        return clean.endsWith(".apk", ignoreCase = true) &&
            !clean.contains("..") &&
            !clean.contains('/') &&
            !clean.contains('\\')
    }

    fun buildInstallCommand(remoteApkPath: String): String {
        require(remoteApkPath.startsWith("/data/local/tmp/") && remoteApkPath.endsWith(".apk")) {
            "Caminho remoto inválido para instalação de APK."
        }
        require(!remoteApkPath.contains('"') && !remoteApkPath.contains(';') && !remoteApkPath.contains('`')) {
            "Caminho remoto contém caracteres não permitidos."
        }
        return "pm install -r -g \"$remoteApkPath\""
    }

    fun buildGrantCommands(packageName: String, sdkInt: Int): List<String> {
        require(isValidPackageName(packageName)) { "Nome de pacote inválido: $packageName" }
        val cmds = mutableListOf(
            "pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
        )
        if (sdkInt >= 33) {
            cmds.add("pm grant $packageName android.permission.POST_NOTIFICATIONS")
        }
        cmds.add("dumpsys deviceidle whitelist +$packageName")
        return cmds
    }

    /** Normaliza a saída de `settings get secure android_id` (hex de 16 dígitos). */
    fun sanitizeAndroidId(raw: String): String {
        val clean = raw.trim().lines().lastOrNull { it.isNotBlank() } ?: ""
        return Regex("[0-9a-fA-F]{4,32}").find(clean)?.value ?: ""
    }

    /** Salva o ID do aparelho para acesso VPS (prefs do app). */
    private fun saveVpsDeviceId(context: Context, report: ProvisionReport) {
        val id = report.deviceId ?: return
        try {
            val prefs = context.getSharedPreferences("AdbStrakerPrefs", Context.MODE_PRIVATE)
            val key = report.detectedWifiIp?.trim().takeUnless { it.isNullOrBlank() } ?: "last"
            val raw = prefs.getString("device_ids_by_ip", "{}") ?: "{}"
            val obj = try { org.json.JSONObject(raw) } catch (_: Throwable) { org.json.JSONObject() }
            obj.put(key, id)
            prefs.edit()
                .putString("device_ids_by_ip", obj.toString())
                .putString("last_vps_device_id", id)
                .apply()
        } catch (_: Throwable) {}
    }

    fun isInstallSuccess(output: String, exitCode: Int): Boolean {
        return exitCode == 0 && output.contains("Success", ignoreCase = true)
    }

    fun friendlyInstallError(rawOutput: String): String {
        val msg = rawOutput.trim()
        return when {
            msg.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", ignoreCase = true) ->
                "Já existe uma versão instalada com assinatura diferente. Remova o app antigo no dispositivo e tente novamente."
            msg.contains("INSTALL_FAILED_VERSION_DOWNGRADE", ignoreCase = true) ->
                "A versão instalada no aparelho é mais nova do que este APK."
            msg.contains("INSTALL_FAILED_INSUFFICIENT_STORAGE", ignoreCase = true) ->
                "Espaço insuficiente no aparelho alvo para instalar o APK."
            msg.contains("INSTALL_FAILED_USER_RESTRICTED", ignoreCase = true) ||
                msg.contains("INSTALL_CANCELED_BY_USER", ignoreCase = true) ->
                "Instalação via USB bloqueada no aparelho alvo (comum em MIUI/HyperOS). Ative 'Instalar via USB' nas Opções de Desenvolvedor."
            msg.contains("INSTALL_FAILED_INVALID_APK", ignoreCase = true) ||
                msg.contains("INSTALL_PARSE_FAILED", ignoreCase = true) ->
                "O arquivo selecionado não é um APK válido ou está corrompido."
            msg.contains("INSTALL_FAILED_NO_MATCHING_ABIS", ignoreCase = true) ->
                "Este APK não é compatível com a arquitetura (CPU) do aparelho alvo."
            msg.contains("device unauthorized", ignoreCase = true) ||
                msg.contains("auth", ignoreCase = true) ->
                "Dispositivo não autorizado: confirme 'Permitir depuração USB' na tela do aparelho alvo (ou use um mouse USB OTG)."
            msg.isBlank() -> "O comando pm install falhou sem detalhes."
            else -> msg.take(240)
        }
    }

    suspend fun extractBundledHelperApk(context: Context): Result<File> = withContext(Dispatchers.IO) {
        try {
            val outFile = File(context.cacheDir, COMPANION_ASSET_NAME)
            context.assets.open(COMPANION_ASSET_NAME).use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            if (!outFile.exists() || outFile.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("O APK do AdbStraker Helper está vazio."))
            }
            Result.success(outFile)
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException("APK do AdbStraker Helper não encontrado nos assets: ${t.message}")
            )
        }
    }

    suspend fun deployBundledHelperOverUsb(
        context: Context,
        usbAdbManager: UsbAdbManager,
        activeUsbAdbManager: AdbManager? = null,
        enableTcpIp5555: Boolean = false,
        onProgress: (String) -> Unit
    ): ProvisionReport = withContext(Dispatchers.IO) {
        val apkRes = extractBundledHelperApk(context)
        val apkFile = apkRes.getOrElse { err ->
            return@withContext ProvisionReport(
                success = false,
                transport = DeployTransport.USB_OTG,
                title = "Helper indisponível",
                details = listOf(err.message ?: "Não foi possível extrair o APK do Helper.")
            )
        }
        executeOverUsb(
            context = context,
            usbAdbManager = usbAdbManager,
            activeUsbAdbManager = activeUsbAdbManager,
            apkFile = apkFile,
            displayTitle = "AdbStraker Helper",
            isCompanionHelper = true,
            enableTcpIp5555 = enableTcpIp5555,
            onProgress = onProgress
        )
    }

    suspend fun installCustomApkOverUsb(
        context: Context,
        usbAdbManager: UsbAdbManager,
        apkFile: File,
        displayName: String,
        activeUsbAdbManager: AdbManager? = null,
        onProgress: (String) -> Unit
    ): ProvisionReport = withContext(Dispatchers.IO) {
        executeOverUsb(
            context = context,
            usbAdbManager = usbAdbManager,
            activeUsbAdbManager = activeUsbAdbManager,
            apkFile = apkFile,
            displayTitle = displayName,
            isCompanionHelper = false,
            enableTcpIp5555 = false,
            onProgress = onProgress
        )
    }

    suspend fun deployBundledHelperOverWifi(
        context: Context,
        host: String,
        port: Int,
        activeWifiAdbManager: AdbManager? = null,
        onProgress: (String) -> Unit
    ): ProvisionReport = withContext(Dispatchers.IO) {
        val apkRes = extractBundledHelperApk(context)
        val apkFile = apkRes.getOrElse { err ->
            return@withContext ProvisionReport(
                success = false,
                transport = DeployTransport.WIFI_ADB,
                title = "Helper indisponível",
                details = listOf(err.message ?: "Não foi possível extrair o APK do Helper.")
            )
        }
        executeOverWifi(
            context = context,
            host = host,
            port = port,
            activeWifiAdbManager = activeWifiAdbManager,
            apkFile = apkFile,
            displayTitle = "AdbStraker Helper",
            isCompanionHelper = true,
            onProgress = onProgress
        )
    }

    suspend fun installCustomApkOverWifi(
        context: Context,
        host: String,
        port: Int,
        apkFile: File,
        displayName: String,
        activeWifiAdbManager: AdbManager? = null,
        onProgress: (String) -> Unit
    ): ProvisionReport = withContext(Dispatchers.IO) {
        executeOverWifi(
            context = context,
            host = host,
            port = port,
            activeWifiAdbManager = activeWifiAdbManager,
            apkFile = apkFile,
            displayTitle = displayName,
            isCompanionHelper = false,
            onProgress = onProgress
        )
    }

    private suspend fun executeOverUsb(
        context: Context,
        usbAdbManager: UsbAdbManager,
        activeUsbAdbManager: AdbManager?,
        apkFile: File,
        displayTitle: String,
        isCompanionHelper: Boolean,
        enableTcpIp5555: Boolean,
        onProgress: (String) -> Unit
    ): ProvisionReport {
        val details = mutableListOf<String>()
        var tempScope: CoroutineScope? = null
        var tempBridge: UsbAdbManager.UsbAdbBridge? = null
        var tempAdb: AdbManager? = null

        return try {
            val manager: AdbManager = if (activeUsbAdbManager != null && activeUsbAdbManager.isConnected) {
                onProgress("Reutilizando sessão USB ADB ativa…")
                details.add("Sessão USB ADB ativa reutilizada.")
                activeUsbAdbManager
            } else {
                onProgress("Procurando dispositivo USB OTG…")
                val discovered = usbAdbManager.findConnectedAdbDevice()
                    ?: return ProvisionReport(
                        success = false,
                        transport = DeployTransport.USB_OTG,
                        title = "Nenhum dispositivo USB detectado",
                        details = listOf(
                            "Conecte o aparelho alvo com um cabo Tipo-C / OTG de dados.",
                            "Verifique se Opções de Desenvolvedor e Depuração USB estão ativados."
                        )
                    )
                if (!discovered.hasPermission) {
                    usbAdbManager.requestPermission(discovered.device)
                    return ProvisionReport(
                        success = false,
                        transport = DeployTransport.USB_OTG,
                        title = "Permissão USB necessária",
                        details = listOf("Toque em 'Permitir' no aviso USB do Android e repita a operação.")
                    )
                }

                onProgress("Abrindo ponte USB ADB…")
                val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
                tempScope = scope
                val bridge = usbAdbManager.startBridge(discovered, scope)
                tempBridge = bridge
                val adb = AdbManager(context)
                tempAdb = adb
                onProgress("Autenticando chave ADB (confirme na tela do alvo se solicitado)…")
                adb.connect("127.0.0.1", bridge.port)
                details.add("Conexão USB OTG autorizada.")
                adb
            }

            val report = runProvisionSteps(
                adb = manager,
                transport = DeployTransport.USB_OTG,
                apkFile = apkFile,
                displayTitle = displayTitle,
                isCompanionHelper = isCompanionHelper,
                enableTcpIp5555 = enableTcpIp5555,
                details = details,
                onProgress = onProgress
            )
            saveVpsDeviceId(context, report)
            report
        } catch (t: Throwable) {
            AppLogBuffer.add(TAG, "Erro USB ao instalar $displayTitle: ${t.message}", isError = true)
            ProvisionReport(
                success = false,
                transport = DeployTransport.USB_OTG,
                title = "Falha na instalação via USB",
                details = details + friendlyInstallError(t.message.orEmpty())
            )
        } finally {
            tempAdb?.disconnect()
            if (tempBridge != null) {
                try { tempBridge.close() } catch (_: Throwable) {}
                usbAdbManager.stopBridge()
            }
            tempScope?.cancel()
        }
    }

    private suspend fun executeOverWifi(
        context: Context,
        host: String,
        port: Int,
        activeWifiAdbManager: AdbManager?,
        apkFile: File,
        displayTitle: String,
        isCompanionHelper: Boolean,
        onProgress: (String) -> Unit
    ): ProvisionReport {
        val cleanHost = host.trim()
        if (cleanHost.isBlank() || port !in 1..65535) {
            return ProvisionReport(
                success = false,
                transport = DeployTransport.WIFI_ADB,
                title = "Endereço inválido",
                details = listOf("Informe um endereço IP:porta válido (ex.: 192.168.1.25:5555).")
            )
        }

        val details = mutableListOf<String>()
        var tempAdb: AdbManager? = null
        return try {
            val manager: AdbManager = if (activeWifiAdbManager != null && activeWifiAdbManager.isConnected) {
                onProgress("Reutilizando sessão Wi-Fi ADB ativa…")
                details.add("Sessão Wi-Fi ADB ativa reutilizada.")
                activeWifiAdbManager
            } else {
                onProgress("Conectando ao ADB em $cleanHost:$port…")
                val adb = AdbManager(context)
                tempAdb = adb
                adb.connect(cleanHost, port)
                details.add("Conectado via Wi-Fi ADB ($cleanHost:$port).")
                adb
            }

            val report = runProvisionSteps(
                adb = manager,
                transport = DeployTransport.WIFI_ADB,
                apkFile = apkFile,
                displayTitle = displayTitle,
                isCompanionHelper = isCompanionHelper,
                enableTcpIp5555 = false,
                details = details,
                onProgress = onProgress
            )
            saveVpsDeviceId(context, report)
            report
        } catch (t: Throwable) {
            AppLogBuffer.add(TAG, "Erro Wi-Fi ao instalar $displayTitle: ${t.message}", isError = true)
            ProvisionReport(
                success = false,
                transport = DeployTransport.WIFI_ADB,
                title = "Falha na instalação via Wi-Fi",
                details = details + friendlyInstallError(t.message.orEmpty())
            )
        } finally {
            tempAdb?.disconnect()
        }
    }

    private suspend fun runProvisionSteps(
        adb: AdbManager,
        transport: DeployTransport,
        apkFile: File,
        displayTitle: String,
        isCompanionHelper: Boolean,
        enableTcpIp5555: Boolean,
        details: MutableList<String>,
        onProgress: (String) -> Unit
    ): ProvisionReport {
        val installRes = adb.installApk(apkFile, onProgress)
        installRes.onSuccess { msg ->
            details.add(msg)
        }.onFailure { err ->
            return ProvisionReport(
                success = false,
                transport = transport,
                title = "Falha ao instalar $displayTitle",
                details = details + friendlyInstallError(err.message.orEmpty())
            )
        }

        if (isCompanionHelper) {
            val cfgRes = adb.configureCompanionHelper(onProgress = onProgress)
            cfgRes.onSuccess { steps ->
                details.addAll(steps)
            }.onFailure { err ->
                details.add("Aviso ao configurar Helper: ${err.message}")
            }
        }

        var vpsDeviceId: String? = null
        if (isCompanionHelper) {
            onProgress("Lendo ID do aparelho para acesso VPS…")
            try {
                val clean = sanitizeAndroidId(
                    adb.runReadOnlyCommand("settings get secure android_id").getOrNull() ?: ""
                )
                if (clean.isNotBlank()) {
                    vpsDeviceId = clean
                    details.add("ID para acesso VPS: $clean")
                }
            } catch (_: Throwable) {}
        }

        var detectedIp: String? = null
        var tcpIpDone = false
        if (transport == DeployTransport.USB_OTG) {
            onProgress("Lendo IP Wi-Fi do dispositivo…")
            detectedIp = adb.getWifiIpAddress()
            if (!detectedIp.isNullOrBlank()) {
                details.add("IP Wi-Fi detectado e pronto para salvar: $detectedIp")
            }

            if (enableTcpIp5555) {
                onProgress("Ativando porta Wi-Fi ADB 5555…")
                adb.enableTcpIpMode(AdbManager.DEFAULT_PORT).onSuccess {
                    tcpIpDone = true
                    details.add("Porta TCP/IP 5555 ativada (lembrete: fecha ao reiniciar o aparelho).")
                }.onFailure { err ->
                    details.add("Aviso ao ativar porta 5555: ${err.message}")
                }
            }
        }

        val summaryTitle = if (isCompanionHelper) {
            "AdbStraker Helper instalado e configurado"
        } else {
            "$displayTitle instalado com sucesso"
        }
        AppLogBuffer.add(TAG, "$summaryTitle (${transport.label})")

        return ProvisionReport(
            success = true,
            transport = transport,
            title = summaryTitle,
            details = details,
            detectedWifiIp = detectedIp,
            tcpIpEnabled = tcpIpDone,
            deviceId = vpsDeviceId
        )
    }
}
