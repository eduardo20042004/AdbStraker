package com.revivelink.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.revivelink.adb.AdbManager
import com.revivelink.data.AppLogBuffer
import com.revivelink.data.RecordedFileItem
import com.revivelink.data.RecordingRepository
import com.revivelink.security.AuditSeverity
import com.revivelink.security.DeviceSecurityAuditor
import com.revivelink.security.SecurityAuditReport
import com.revivelink.security.SecurityFinding
import com.revivelink.ui.theme.AppThemePreset
import com.revivelink.ui.theme.NeuAccentCoral
import com.revivelink.ui.theme.NeuAmber
import com.revivelink.ui.theme.NeuAmberSoft
import com.revivelink.ui.theme.NeuBackground
import com.revivelink.ui.theme.NeuCyanLive
import com.revivelink.ui.theme.NeuCyanSoft
import com.revivelink.ui.theme.NeuDivider
import com.revivelink.ui.theme.NeuError
import com.revivelink.ui.theme.NeuErrorSoft
import com.revivelink.ui.theme.NeuSuccess
import com.revivelink.ui.theme.NeuSuccessSoft
import com.revivelink.ui.theme.NeuSurface
import com.revivelink.ui.theme.NeuSurfaceBright
import com.revivelink.ui.theme.NeuSurfaceSunken
import com.revivelink.ui.theme.NeuTextMuted
import com.revivelink.ui.theme.NeuTextPrimary
import com.revivelink.ui.theme.NeuTextSecondary
import kotlinx.coroutines.launch

@Composable
private fun DrawerSubScreenHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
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
            modifier = Modifier.testTag("subscreen_back_button")
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = NeuTextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = NeuTextMuted,
                fontSize = 11.5.sp,
                maxLines = 1
            )
        }
        trailing?.invoke()
    }
}

@Composable
fun RecordedFilesScreen(
    repository: RecordingRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var files by remember { mutableStateOf(repository.listFiles()) }

    fun refresh() {
        files = repository.listFiles()
    }

    Scaffold(containerColor = NeuBackground) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            DrawerSubScreenHeader(
                title = "Vídeos e Capturas",
                subtitle = "${files.size} arquivo(s) salvo(s) localmente",
                onBack = onBack,
                trailing = {
                    NeumorphicIconButton(
                        onClick = { refresh() },
                        icon = Icons.Default.Refresh,
                        contentDescription = "Atualizar lista",
                        isCircle = true,
                        visualSize = 38.dp,
                        iconSize = 18.dp
                    )
                }
            )

            Spacer(modifier = Modifier.height(14.dp))

            NeumorphicCard(
                cornerRadius = 16.dp,
                shadowOffset = 3.dp,
                shadowBlur = 6.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = NeuAccentCoral,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = repository.getRecordingsDir().absolutePath,
                        color = NeuTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (files.isEmpty()) {
                NeumorphicCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(28.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .neumorphicSunken(cornerRadius = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = null,
                                tint = NeuTextMuted,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Nenhuma gravação ainda",
                            color = NeuTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Conecte a um aparelho autorizado e use Gravar Vídeo e Baixar ou o botão de Captura de Tela para salvar localmente.",
                            color = NeuTextMuted,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(files, key = { it.file.absolutePath }) { item: RecordedFileItem ->
                        NeumorphicCard(
                            cornerRadius = 18.dp,
                            shadowOffset = 4.dp,
                            shadowBlur = 8.dp,
                            contentPadding = PaddingValues(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (item.isVideo) NeuCyanLive.copy(alpha = 0.14f) else NeuSuccessSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (item.isVideo) Icons.Default.Videocam else Icons.Default.Image,
                                        contentDescription = null,
                                        tint = if (item.isVideo) NeuCyanLive else NeuSuccess,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        color = NeuTextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${item.formattedSize} · ${item.formattedDate}",
                                        color = NeuTextMuted,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                NeumorphicButton(
                                    onClick = {
                                        if (!repository.openFile(item.file)) {
                                            Toast.makeText(context, "Nenhum app disponível para abrir este arquivo", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Abrir", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                NeumorphicIconButton(
                                    onClick = { repository.shareFile(item.file) },
                                    icon = Icons.Default.Share,
                                    contentDescription = "Compartilhar ${item.name}",
                                    visualSize = 40.dp,
                                    iconSize = 18.dp
                                )
                                NeumorphicIconButton(
                                    onClick = {
                                        repository.deleteFile(item.file)
                                        refresh()
                                    },
                                    icon = Icons.Default.DeleteOutline,
                                    contentDescription = "Excluir ${item.name}",
                                    tint = NeuError,
                                    visualSize = 40.dp,
                                    iconSize = 18.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SecurityAuthScreen(
    pairedCount: Int,
    activeAdbManager: AdbManager? = null,
    activeDeviceName: String? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val localAdbManager = remember { AdbManager(context) }
    val fingerprint = remember { localAdbManager.getKeyFingerprint() }
    val hasNotificationPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    var isAuditing by remember { mutableStateOf(false) }
    var auditReport by remember { mutableStateOf<SecurityAuditReport?>(null) }
    var auditError by remember { mutableStateOf<String?>(null) }

    val canAudit = activeAdbManager != null && activeAdbManager.isConnected

    Scaffold(containerColor = NeuBackground) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DrawerSubScreenHeader(
                title = "Segurança e Auditoria",
                subtitle = "Chaves ADB e postura real do dispositivo",
                onBack = onBack
            )

            // Auditoria Real Defensiva (somente leitura)
            NeumorphicCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeuCyanSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = NeuCyanLive)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auditoria Real (Somente Leitura)",
                            color = NeuTextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (canAudit) {
                                "Conectado: ${activeDeviceName ?: "Dispositivo autorizado"}"
                            } else {
                                "Conecte um aparelho autorizado para auditar"
                            },
                            color = if (canAudit) NeuSuccess else NeuTextMuted,
                            fontSize = 11.5.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Executa verificações defensivas reais (getprop, settings get, getenforce) no dispositivo autorizado já conectado. Nenhum dado é inventado ou alterado no alvo.",
                    color = NeuTextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                NeumorphicButton(
                    onClick = {
                        val mgr = activeAdbManager ?: return@NeumorphicButton
                        isAuditing = true
                        auditError = null
                        coroutineScope.launch {
                            val result = DeviceSecurityAuditor.runAudit(mgr)
                            isAuditing = false
                            result.onSuccess { report ->
                                auditReport = report
                            }.onFailure { err ->
                                auditError = err.message ?: "Falha ao executar auditoria real"
                            }
                        }
                    },
                    enabled = canAudit && !isAuditing,
                    isAccentCoral = canAudit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("run_security_audit_button")
                ) {
                    if (isAuditing) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Lendo propriedades reais…", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                    } else {
                        Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (canAudit) "Executar Auditoria Real" else "Conecte um dispositivo primeiro",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                if (!auditError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(NeuErrorSoft)
                            .padding(10.dp)
                    ) {
                        Text(text = auditError!!, color = NeuError, fontSize = 11.5.sp)
                    }
                }
            }

            auditReport?.let { report ->
                NeumorphicCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = report.deviceLabel,
                                color = NeuTextPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = report.androidLabel,
                                color = NeuTextMuted,
                                fontSize = 11.5.sp
                            )
                        }
                        NeumorphicStatusPill(
                            text = "Nota ${report.score}/100",
                            dotColor = when {
                                report.score >= 85 -> NeuSuccess
                                report.score >= 60 -> NeuAmber
                                else -> NeuError
                            },
                            backgroundColor = when {
                                report.score >= 85 -> NeuSuccessSoft
                                report.score >= 60 -> NeuAmberSoft
                                else -> NeuErrorSoft
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "${report.criticalCount} crítico(s) · ${report.highCount} alto(s) · ${report.mediumCount} médio(s) · ${report.okCount} ok · ${report.infoCount} info",
                        color = NeuTextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        report.findings.forEach { finding ->
                            SecurityFindingCard(finding)
                        }
                    }
                }
            }

            // Identidade RSA local
            NeumorphicCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeuSuccessSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = NeuSuccess)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Identidade RSA ADB 2048-bit",
                            color = NeuTextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Armazenada somente no sandbox local do app",
                            color = NeuTextMuted,
                            fontSize = 11.5.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .neumorphicSunken(cornerRadius = 12.dp)
                        .padding(12.dp)
                ) {
                    Text(
                        text = "SHA-256: $fingerprint",
                        color = NeuTextPrimary,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            NeumorphicCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "VERIFICAÇÕES LOCAIS",
                    color = NeuTextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                SecurityInfoRow(
                    label = "Dispositivos pareados autorizados",
                    value = "$pairedCount salvo(s)",
                    isHealthy = pairedCount > 0
                )
                Spacer(modifier = Modifier.height(8.dp))
                SecurityInfoRow(
                    label = "Permissão de notificações",
                    value = if (hasNotificationPermission) "Concedida" else "Não concedida",
                    isHealthy = hasNotificationPermission
                )
                Spacer(modifier = Modifier.height(8.dp))
                SecurityInfoRow(
                    label = "Modo de transporte",
                    value = "Somente Wi-Fi / USB local",
                    isHealthy = true
                )
            }

            NeumorphicCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Política de Segurança Autorizada",
                    color = NeuTextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "O ReviveLink conecta apenas a dispositivos que você autoriza explicitamente via QR Code, código manual de 6 dígitos ou confirmação USB. Não utiliza exploits, força bruta, nuvem ou telemetria externa.",
                    color = NeuTextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun SecurityFindingCard(finding: SecurityFinding) {
    val (accent, soft) = when (finding.severity) {
        AuditSeverity.CRITICO -> NeuError to NeuErrorSoft
        AuditSeverity.ALTO -> NeuAccentCoral to NeuErrorSoft
        AuditSeverity.MEDIO -> NeuAmber to NeuAmberSoft
        AuditSeverity.INFO -> NeuCyanLive to NeuCyanSoft
        AuditSeverity.OK -> NeuSuccess to NeuSuccessSoft
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .neumorphicSunken(cornerRadius = 12.dp, backgroundColor = NeuSurfaceSunken)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = finding.title,
                color = NeuTextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            NeumorphicStatusPill(
                text = finding.severity.label,
                dotColor = accent,
                backgroundColor = soft,
                textColor = accent
            )
        }
        Text(
            text = finding.rawValue,
            color = NeuTextMuted,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = finding.description,
            color = NeuTextSecondary,
            fontSize = 11.5.sp,
            lineHeight = 15.5.sp
        )
        if (finding.severity != AuditSeverity.OK) {
            Text(
                text = "Correção: ${finding.recommendation}",
                color = NeuTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun SecurityInfoRow(label: String, value: String, isHealthy: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = NeuTextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(8.dp))
        NeumorphicStatusPill(
            text = value,
            dotColor = if (isHealthy) NeuSuccess else NeuAccentCoral,
            backgroundColor = if (isHealthy) NeuSuccessSoft else NeuSurfaceBright
        )
    }
}

@Composable
fun AppSettingsScreen(
    selectedTheme: AppThemePreset,
    onThemeChange: (AppThemePreset) -> Unit,
    defaultMaxSize: Int,
    onDefaultMaxSizeChange: (Int) -> Unit,
    defaultRecordSeconds: Int,
    onDefaultRecordSecondsChange: (Int) -> Unit,
    autoReconnect: Boolean,
    onAutoReconnectChange: (Boolean) -> Unit,
    defaultScreenOff: Boolean,
    onDefaultScreenOffChange: (Boolean) -> Unit,
    autoWirelessOnUsbDisconnect: Boolean,
    onAutoWirelessOnUsbDisconnectChange: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val logs by AppLogBuffer.entries.collectAsState()
    val resolutionOptions = listOf(720, 1280, 1920)
    val durationOptions = listOf(10, 30, 60, 120)

    Scaffold(containerColor = NeuBackground) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DrawerSubScreenHeader(
                title = "Configurações e Logs",
                subtitle = "Temas, padrões, USB→Wi-Fi e diagnóstico",
                onBack = onBack
            )

            // Seletor de Temas (4 paletas neumórficas)
            NeumorphicCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Palette,
                        contentDescription = null,
                        tint = NeuAccentCoral,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "TEMA VISUAL",
                        color = NeuTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                ThemePresetSelector(
                    selected = selectedTheme,
                    onSelect = onThemeChange
                )
            }

            NeumorphicCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "RESOLUÇÃO MÁXIMA PADRÃO",
                    color = NeuTextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                NeumorphicSegmentedControl(
                    options = resolutionOptions,
                    selectedOption = defaultMaxSize,
                    labelProvider = { "${it}px" },
                    onSelect = onDefaultMaxSizeChange
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "DURAÇÃO PADRÃO DE GRAVAÇÃO",
                    color = NeuTextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                NeumorphicSegmentedControl(
                    options = durationOptions,
                    selectedOption = if (defaultRecordSeconds in durationOptions) defaultRecordSeconds else 30,
                    labelProvider = { "${it}s" },
                    onSelect = onDefaultRecordSecondsChange
                )

                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(NeuDivider)
                )
                Spacer(modifier = Modifier.height(12.dp))

                SettingToggleRow(
                    title = "Reconectar automaticamente",
                    subtitle = "Tenta reconectar com backoff quando o Wi-Fi voltar",
                    checked = autoReconnect,
                    onCheckedChange = onAutoReconnectChange
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingToggleRow(
                    title = "Desligar tela do alvo",
                    subtitle = "Apaga o visor físico ao iniciar o espelhamento",
                    checked = defaultScreenOff,
                    onCheckedChange = onDefaultScreenOffChange
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingToggleRow(
                    title = "Configurar Wi-Fi ao desconectar USB",
                    subtitle = "Ativa tcpip:5555 ao encerrar sessão USB e salva o IP (dura até reiniciar o alvo)",
                    checked = autoWirelessOnUsbDisconnect,
                    onCheckedChange = onAutoWirelessOnUsbDisconnectChange
                )
            }

            // Logs ao vivo
            NeumorphicCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "LOGS DA SESSÃO (${logs.size})",
                        color = NeuTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        NeumorphicIconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("ReviveLink Logs", AppLogBuffer.exportText()))
                                Toast.makeText(context, "Logs copiados", Toast.LENGTH_SHORT).show()
                            },
                            icon = Icons.Default.ContentCopy,
                            contentDescription = "Copiar logs",
                            visualSize = 34.dp,
                            iconSize = 16.dp
                        )
                        NeumorphicIconButton(
                            onClick = { AppLogBuffer.clear() },
                            icon = Icons.Default.DeleteSweep,
                            contentDescription = "Limpar logs",
                            visualSize = 34.dp,
                            iconSize = 16.dp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .neumorphicSunken(cornerRadius = 12.dp, backgroundColor = NeuSurfaceSunken)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (logs.isEmpty()) {
                        Text(
                            text = "Nenhum evento registrado nesta sessão ainda.",
                            color = NeuTextMuted,
                            fontSize = 11.5.sp
                        )
                    } else {
                        logs.takeLast(30).reversed().forEach { entry ->
                            Text(
                                text = "[${entry.timestamp}] ${entry.tag}: ${entry.message}",
                                color = if (entry.isError) NeuError else NeuTextPrimary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = NeuTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            Text(text = subtitle, color = NeuTextMuted, fontSize = 11.5.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NeuSuccess,
                uncheckedThumbColor = NeuTextSecondary,
                uncheckedTrackColor = NeuSurfaceSunken,
                uncheckedBorderColor = NeuDivider
            )
        )
    }
}
