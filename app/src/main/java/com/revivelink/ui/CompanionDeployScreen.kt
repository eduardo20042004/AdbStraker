package com.revivelink.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.revivelink.adb.AdbManager
import com.revivelink.provisioning.CompanionProvisioner
import com.revivelink.provisioning.ProvisionReport
import com.revivelink.ui.theme.NeuAccentCoral
import com.revivelink.ui.theme.NeuAmber
import com.revivelink.ui.theme.NeuAmberSoft
import com.revivelink.ui.theme.NeuBackground
import com.revivelink.ui.theme.NeuBorderSoft
import com.revivelink.ui.theme.NeuCyanLive
import com.revivelink.ui.theme.NeuDivider
import com.revivelink.ui.theme.NeuError
import com.revivelink.ui.theme.NeuErrorSoft
import com.revivelink.ui.theme.NeuSuccess
import com.revivelink.ui.theme.NeuSuccessSoft
import com.revivelink.ui.theme.NeuSurfaceBright
import com.revivelink.ui.theme.NeuTextMuted
import com.revivelink.ui.theme.NeuTextPrimary
import com.revivelink.ui.theme.NeuTextSecondary
import com.revivelink.usb.UsbAdbManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private data class PickedApk(
    val file: File,
    val displayName: String,
    val sizeBytes: Long
)

@Composable
fun CompanionDeployScreen(
    usbAdbManager: UsbAdbManager,
    initialWifiTarget: String,
    activeUsbAdbManager: AdbManager?,
    activeWifiAdbManager: AdbManager?,
    onWifiIpDetected: (String, Int) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var discoveredUsb by remember { mutableStateOf(usbAdbManager.findConnectedAdbDevice()) }
    var wifiTarget by remember { mutableStateOf(initialWifiTarget) }
    var enableTcpIpAfterUsb by remember { mutableStateOf(false) }

    var isBusy by remember { mutableStateOf(false) }
    var progressMessage by remember { mutableStateOf<String?>(null) }
    var lastReport by remember { mutableStateOf<ProvisionReport?>(null) }

    var pickedApk by remember { mutableStateOf<PickedApk?>(null) }
    var pickerError by remember { mutableStateOf<String?>(null) }

    val apkPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        pickerError = null
        scope.launch {
            val res = copyPickedApkToCache(context, uri)
            res.onSuccess { copied ->
                pickedApk = copied
            }.onFailure { err ->
                pickedApk = null
                pickerError = err.message ?: "Não foi possível carregar o APK selecionado."
            }
        }
    }

    fun parseWifiTarget(): Pair<String, Int>? {
        val parts = wifiTarget.trim().split(":")
        val ip = parts.getOrNull(0)?.trim().orEmpty()
        val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: AdbManager.DEFAULT_PORT
        if (ip.isBlank() || port !in 1..65535) return null
        return ip to port
    }

    fun runTask(block: suspend () -> ProvisionReport) {
        if (isBusy) return
        isBusy = true
        lastReport = null
        progressMessage = "Preparando operação…"
        scope.launch {
            val report = block()
            isBusy = false
            progressMessage = null
            lastReport = report
            report.detectedWifiIp?.takeIf { it.isNotBlank() }?.let { ip ->
                onWifiIpDetected(ip, AdbManager.DEFAULT_PORT)
                wifiTarget = "$ip:${AdbManager.DEFAULT_PORT}"
            }
        }
    }

    Scaffold(containerColor = NeuBackground) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NeumorphicIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Voltar",
                    isCircle = true,
                    visualSize = 40.dp,
                    iconSize = 19.dp,
                    modifier = Modifier.testTag("companion_back_button")
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Helper e APKs",
                        color = NeuTextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Instalação autorizada via USB OTG ou Wi-Fi ADB",
                        color = NeuTextMuted,
                        fontSize = 11.5.sp,
                        maxLines = 1
                    )
                }
                NeumorphicIconButton(
                    onClick = { discoveredUsb = usbAdbManager.findConnectedAdbDevice() },
                    icon = Icons.Default.Refresh,
                    contentDescription = "Atualizar status USB",
                    isCircle = true,
                    visualSize = 38.dp,
                    iconSize = 18.dp,
                    modifier = Modifier.testTag("companion_refresh_usb_button")
                )
            }

            // Honest Android limitations card
            NeumorphicCard(
                cornerRadius = 18.dp,
                backgroundColor = NeuAmberSoft,
                borderColor = NeuAmber.copy(alpha = 0.45f),
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = NeuAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Limites reais do Android",
                            color = NeuTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "• Nenhum APK pode ignorar ou confirmar sozinho o aviso \"Permitir depuração USB?\". Se o toque da tela falhar, conecte um mouse USB OTG ao aparelho alvo para confirmar a 1ª vez.",
                            color = NeuTextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                        Text(
                            text = "• O AdbStraker Helper é transparente (exibe notificação ativa): evita a expiração da chave em 7 dias, reativa a Depuração sem fio (Android 11+) e responde na rede local (UDP 45454).",
                            color = NeuTextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                        Text(
                            text = "• A porta TCP/IP 5555 legada fecha ao reiniciar o aparelho alvo.",
                            color = NeuTextMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }

            // Section 1: Bundled AdbStraker Helper
            NeumorphicCard(
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Android,
                            contentDescription = null,
                            tint = NeuSuccess,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AdbStraker Helper (embutido)",
                                color = NeuTextPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Pacote: ${CompanionProvisioner.COMPANION_PACKAGE} • v1.1.0",
                                color = NeuTextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }

                    // USB Status Pill
                    val usbStatusText = when {
                        activeUsbAdbManager?.isConnected == true -> "Sessão USB ADB ativa (será reutilizada)"
                        discoveredUsb == null -> "Nenhum aparelho USB OTG detectado"
                        discoveredUsb?.hasPermission == true -> "USB detectado: ${discoveredUsb?.device?.productName ?: "Dispositivo ADB"}"
                        else -> "USB detectado — permissão pendente"
                    }
                    NeumorphicCard(
                        cornerRadius = 12.dp,
                        shadowOffset = 2.dp,
                        shadowBlur = 4.dp,
                        backgroundColor = if (discoveredUsb != null || activeUsbAdbManager?.isConnected == true) NeuSuccessSoft else NeuSurfaceBright,
                        borderColor = if (discoveredUsb != null || activeUsbAdbManager?.isConnected == true) NeuSuccess.copy(alpha = 0.35f) else NeuBorderSoft,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Usb,
                                contentDescription = null,
                                tint = if (discoveredUsb != null || activeUsbAdbManager?.isConnected == true) NeuSuccess else NeuTextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = usbStatusText,
                                color = NeuTextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Toggle: also enable TCP/IP 5555 after USB install
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Ativar porta Wi-Fi 5555 após instalar via USB",
                                color = NeuTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Reinicia o adbd (encerra espelhamento USB ativo se houver)",
                                color = NeuTextMuted,
                                fontSize = 10.5.sp
                            )
                        }
                        Switch(
                            checked = enableTcpIpAfterUsb,
                            onCheckedChange = { enableTcpIpAfterUsb = it },
                            enabled = !isBusy,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = NeuAccentCoral,
                                uncheckedThumbColor = NeuTextSecondary,
                                uncheckedTrackColor = NeuDivider
                            )
                        )
                    }

                    if (discoveredUsb != null && discoveredUsb?.hasPermission == false && activeUsbAdbManager?.isConnected != true) {
                        NeumorphicButton(
                            onClick = { discoveredUsb?.device?.let { usbAdbManager.requestPermission(it) } },
                            enabled = !isBusy,
                            isOutlinedCoral = true,
                            cornerRadius = 14.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("companion_usb_permission_button")
                        ) {
                            Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Conceder permissão USB", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }

                    NeumorphicButton(
                        onClick = {
                            runTask {
                                CompanionProvisioner.deployBundledHelperOverUsb(
                                    context = context,
                                    usbAdbManager = usbAdbManager,
                                    activeUsbAdbManager = activeUsbAdbManager,
                                    enableTcpIp5555 = enableTcpIpAfterUsb,
                                    onProgress = { msg -> progressMessage = msg }
                                )
                            }
                        },
                        enabled = !isBusy,
                        isAccentCoral = true,
                        cornerRadius = 14.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("companion_install_usb_button")
                    ) {
                        Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Instalar e configurar Helper via USB OTG", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = "OU VIA WI-FI ADB",
                        color = NeuTextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp
                    )

                    NeumorphicTextField(
                        value = wifiTarget,
                        onValueChange = { wifiTarget = it },
                        placeholder = "192.168.0.145:5555",
                        enabled = !isBusy,
                        leadingIcon = Icons.Default.Wifi,
                        modifier = Modifier.testTag("companion_wifi_target_input")
                    )

                    NeumorphicButton(
                        onClick = {
                            val parsed = parseWifiTarget()
                            if (parsed == null) {
                                lastReport = ProvisionReport(
                                    success = false,
                                    transport = com.revivelink.provisioning.DeployTransport.WIFI_ADB,
                                    title = "Endereço IP inválido",
                                    details = listOf("Digite um IP:porta válido (ex.: 192.168.1.20:5555).")
                                )
                            } else {
                                runTask {
                                    CompanionProvisioner.deployBundledHelperOverWifi(
                                        context = context,
                                        host = parsed.first,
                                        port = parsed.second,
                                        activeWifiAdbManager = activeWifiAdbManager,
                                        onProgress = { msg -> progressMessage = msg }
                                    )
                                }
                            }
                        },
                        enabled = !isBusy,
                        isSuccessTint = true,
                        cornerRadius = 14.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("companion_install_wifi_button")
                    ) {
                        Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Instalar Helper via Wi-Fi ADB", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            // Section 2: Custom APK Installer (zero-permission Document Picker)
            NeumorphicCard(
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = NeuCyanLive,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Instalar APK personalizado",
                            color = NeuTextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Text(
                        text = "Selecione um arquivo .apk no seu celular (sem precisar de permissão de armazenamento) para instalar no aparelho autorizado.",
                        color = NeuTextMuted,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )

                    NeumorphicButton(
                        onClick = { apkPickerLauncher.launch(arrayOf("application/vnd.android.package-archive")) },
                        enabled = !isBusy,
                        cornerRadius = 14.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("companion_pick_apk_button")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = pickedApk?.displayName ?: "Selecionar arquivo .apk",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (pickerError != null) {
                        Text(
                            text = pickerError.orEmpty(),
                            color = NeuError,
                            fontSize = 11.5.sp
                        )
                    }

                    pickedApk?.let { apk ->
                        val sizeMb = apk.sizeBytes / (1024f * 1024f)
                        Text(
                            text = "Selecionado: ${apk.displayName} (${String.format("%.2f", sizeMb)} MB)",
                            color = NeuSuccess,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            NeumorphicButton(
                                onClick = {
                                    runTask {
                                        CompanionProvisioner.installCustomApkOverUsb(
                                            context = context,
                                            usbAdbManager = usbAdbManager,
                                            apkFile = apk.file,
                                            displayName = apk.displayName,
                                            activeUsbAdbManager = activeUsbAdbManager,
                                            onProgress = { msg -> progressMessage = msg }
                                        )
                                    }
                                },
                                enabled = !isBusy,
                                isOutlinedCoral = true,
                                cornerRadius = 12.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("companion_custom_usb_button")
                            ) {
                                Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Via USB", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }

                            NeumorphicButton(
                                onClick = {
                                    val parsed = parseWifiTarget()
                                    if (parsed == null) {
                                        lastReport = ProvisionReport(
                                            success = false,
                                            transport = com.revivelink.provisioning.DeployTransport.WIFI_ADB,
                                            title = "Endereço IP inválido",
                                            details = listOf("Informe um IP:porta válido acima antes de instalar via Wi-Fi.")
                                        )
                                    } else {
                                        runTask {
                                            CompanionProvisioner.installCustomApkOverWifi(
                                                context = context,
                                                host = parsed.first,
                                                port = parsed.second,
                                                apkFile = apk.file,
                                                displayName = apk.displayName,
                                                activeWifiAdbManager = activeWifiAdbManager,
                                                onProgress = { msg -> progressMessage = msg }
                                            )
                                        }
                                    }
                                },
                                enabled = !isBusy,
                                isSuccessTint = true,
                                cornerRadius = 12.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("companion_custom_wifi_button")
                            ) {
                                Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Via Wi-Fi", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Progress indicator
            if (isBusy && progressMessage != null) {
                NeumorphicCard(
                    cornerRadius = 14.dp,
                    backgroundColor = NeuSurfaceBright,
                    contentPadding = PaddingValues(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = NeuAccentCoral,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = progressMessage.orEmpty(),
                            color = NeuTextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Result Report
            lastReport?.let { report ->
                NeumorphicCard(
                    cornerRadius = 16.dp,
                    backgroundColor = if (report.success) NeuSuccessSoft else NeuErrorSoft,
                    borderColor = if (report.success) NeuSuccess.copy(alpha = 0.45f) else NeuError.copy(alpha = 0.45f),
                    contentPadding = PaddingValues(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (report.success) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (report.success) NeuSuccess else NeuError,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${report.title} (${report.transport.label})",
                                color = if (report.success) NeuTextPrimary else NeuError,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        report.details.forEach { line ->
                            Text(
                                text = "• $line",
                                color = NeuTextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

private suspend fun copyPickedApkToCache(context: Context, uri: Uri): Result<PickedApk> = withContext(Dispatchers.IO) {
    try {
        var displayName = "pacote.apk"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
            }
        }

        val safeDisplay = displayName.substringAfterLast('/').substringAfterLast('\\')
        if (!CompanionProvisioner.isValidApkFileName(safeDisplay)) {
            return@withContext Result.failure(IllegalArgumentException("Selecione apenas arquivos com extensão .apk."))
        }

        val outFile = File(context.cacheDir, "custom_install_${System.currentTimeMillis()}.apk")
        var total = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(outFile).use { output ->
                val buffer = ByteArray(16 * 1024)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    total += read
                    if (total > CompanionProvisioner.MAX_APK_BYTES) {
                        outFile.delete()
                        return@withContext Result.failure(
                            IllegalArgumentException("O APK selecionado excede o limite de 120 MB.")
                        )
                    }
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        } ?: return@withContext Result.failure(IllegalStateException("Não foi possível ler o arquivo selecionado."))

        if (total == 0L) {
            outFile.delete()
            return@withContext Result.failure(IllegalArgumentException("O arquivo APK selecionado está vazio."))
        }

        Result.success(PickedApk(outFile, safeDisplay, total))
    } catch (t: Throwable) {
        Result.failure(t)
    }
}
