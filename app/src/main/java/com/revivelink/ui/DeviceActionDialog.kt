package com.revivelink.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.revivelink.adb.AdbPairingManager
import com.revivelink.adb.PairingState
import com.revivelink.ui.theme.NeuAccentCoral
import com.revivelink.ui.theme.NeuAccentCoralBorder
import com.revivelink.ui.theme.NeuBackground
import com.revivelink.ui.theme.NeuBorderSoft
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

data class TargetActionInfo(
    val name: String,
    val ip: String,
    val port: Int,
    val isConnected: Boolean = false,
    val isPaired: Boolean = false,
    val deviceId: String? = null,
    val isOnline: Boolean? = null
)

private val RecordDurationOptions = listOf(10, 30, 60, 120, 300)

/**
 * Neumorphic action dialog for an authorized Android device.
 * Supports manual Wireless Debugging pairing (user-entered 6-digit code or QR code),
 * timed screen recording & pull, and direct Live View / Remote Control launch.
 */
@Composable
fun DeviceActionDialog(
    target: TargetActionInfo,
    pairingManager: AdbPairingManager,
    initialDurationSeconds: Int,
    isRecordingBusy: Boolean,
    recordingMessage: String?,
    onDurationChange: (Int) -> Unit,
    onOpenQrPairing: () -> Unit,
    onPairSuccess: (pairedIp: String) -> Unit,
    onRecordAndPull: (durationSeconds: Int) -> Unit,
    onLaunchLiveView: (viewOnly: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val pairingState by pairingManager.state.collectAsState()

    var pairingCode by remember { mutableStateOf("") }
    var pairingPortText by remember { mutableStateOf("") }
    var durationSeconds by remember(initialDurationSeconds) {
        mutableIntStateOf(initialDurationSeconds.coerceIn(5, 300))
    }

    val isPairing = pairingState is PairingState.Pairing

    Dialog(
        onDismissRequest = { if (!isPairing) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        NeumorphicCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            cornerRadius = 26.dp,
            backgroundColor = NeuBackground,
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "SELECIONAR AÇÃO",
                        color = NeuTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp
                    )
                    NeumorphicIconButton(
                        onClick = { if (!isPairing) onDismiss() },
                        icon = Icons.Default.Close,
                        contentDescription = "Fechar janela",
                        visualSize = 36.dp,
                        iconSize = 18.dp,
                        modifier = Modifier.testTag("action_dialog_close")
                    )
                }

                // Target identity summary
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = target.name.ifBlank { target.ip },
                        color = NeuTextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${target.ip} · Porta ${target.port} · ${
                            when {
                                target.isConnected -> "Conectado"
                                target.isPaired -> "Pareado"
                                else -> "Pareamento manual necessário"
                            }
                        }",
                        color = NeuTextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                NeumorphicCard(
                    cornerRadius = 16.dp,
                    shadowOffset = 3.dp,
                    shadowBlur = 6.dp,
                    backgroundColor = if (target.isConnected) NeuSuccessSoft else NeuSurfaceBright,
                    borderColor = if (target.isConnected) NeuSuccess.copy(alpha = 0.35f) else NeuBorderSoft,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Smartphone,
                            contentDescription = null,
                            tint = if (target.isConnected) NeuSuccess else NeuTextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${target.name.ifBlank { "Dispositivo Android" }} // ${target.ip}",
                                color = NeuTextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Endpoint ADB: ${target.ip}:${target.port}",
                                color = NeuTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                // Authorized Manual Pairing Section
                NeumorphicCard(
                    cornerRadius = 18.dp,
                    shadowOffset = 3.dp,
                    shadowBlur = 6.dp,
                    backgroundColor = NeuSurface,
                    contentPadding = PaddingValues(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = NeuSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "PAREAMENTO MANUAL (DEPURAÇÃO SEM FIO)",
                            color = NeuSuccess,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.3.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Informe o código de 6 dígitos e a porta exibidos na janela de Depuração sem fio do aparelho alvo, ou use QR Code.",
                        color = NeuTextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeumorphicTextField(
                            value = pairingCode,
                            onValueChange = { input ->
                                pairingCode = input.filter { it.isDigit() }.take(6)
                            },
                            placeholder = "PIN 6 dígitos",
                            enabled = !isPairing,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1.35f)
                                .testTag("action_pairing_code_input")
                        )
                        NeumorphicTextField(
                            value = pairingPortText,
                            onValueChange = { input ->
                                pairingPortText = input.filter { it.isDigit() }.take(5)
                            },
                            placeholder = "Porta",
                            enabled = !isPairing,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("action_pairing_port_input")
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeumorphicButton(
                            onClick = {
                                val pPort = pairingPortText.toIntOrNull() ?: 0
                                coroutineScope.launch {
                                    pairingManager.pairAndActivate(
                                        targetIp = target.ip,
                                        pairingPort = pPort,
                                        pairingCode = pairingCode.trim()
                                    )
                                }
                            },
                            enabled = !isPairing && pairingCode.length == 6 && (pairingPortText.toIntOrNull() ?: 0) > 0,
                            isSuccessTint = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("action_pair_button"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            if (isPairing) {
                                CircularProgressIndicator(
                                    color = NeuSuccess,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("PAREANDO…", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            } else {
                                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("PAREAR", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                        }

                        NeumorphicButton(
                            onClick = onOpenQrPairing,
                            enabled = !isPairing,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("action_qr_pair_button"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("QR CODE", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }

                    when (val st = pairingState) {
                        is PairingState.Pairing -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(st.message, color = NeuTextSecondary, fontSize = 11.sp)
                        }
                        is PairingState.Success -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(NeuSuccessSoft)
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeuSuccess, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(st.message, color = NeuTextPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            }
                            onPairSuccess(st.ip)
                        }
                        is PairingState.Error -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(NeuErrorSoft)
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = NeuError, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(st.error, color = NeuError, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            }
                        }
                        else -> Unit
                    }
                }

                // Video Record Duration Selector
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = NeuTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "DURAÇÃO DA GRAVAÇÃO (segundos)",
                        color = NeuTextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.3.sp
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RecordDurationOptions.forEach { sec ->
                        val selected = durationSeconds == sec
                        val shape = RoundedCornerShape(10.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .then(
                                    if (selected) {
                                        Modifier.neumorphicRaised(
                                            cornerRadius = 10.dp,
                                            shadowOffset = 2.dp,
                                            shadowBlur = 4.dp,
                                            backgroundColor = NeuSurfaceBright
                                        )
                                    } else {
                                        Modifier.neumorphicRaised(
                                            cornerRadius = 10.dp,
                                            shadowOffset = 2.dp,
                                            shadowBlur = 4.dp,
                                            backgroundColor = NeuSurface
                                        )
                                    }
                                )
                                .clip(shape)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) NeuAccentCoralBorder else NeuBorderSoft,
                                    shape = shape
                                )
                                .clickable {
                                    durationSeconds = sec
                                    onDurationChange(sec)
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${sec}s",
                                color = if (selected) NeuAccentCoral else NeuTextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Stepper control
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .neumorphicSunken(cornerRadius = 14.dp, backgroundColor = NeuSurfaceSunken)
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$durationSeconds",
                        color = NeuTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    NeumorphicIconButton(
                        onClick = {
                            val next = (durationSeconds - 5).coerceAtLeast(5)
                            durationSeconds = next
                            onDurationChange(next)
                        },
                        icon = Icons.Default.Remove,
                        contentDescription = "Diminuir segundos",
                        visualSize = 32.dp,
                        iconSize = 16.dp,
                        cornerRadius = 9.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    NeumorphicIconButton(
                        onClick = {
                            val next = (durationSeconds + 5).coerceAtMost(300)
                            durationSeconds = next
                            onDurationChange(next)
                        },
                        icon = Icons.Default.Add,
                        contentDescription = "Aumentar segundos",
                        visualSize = 32.dp,
                        iconSize = 16.dp,
                        cornerRadius = 9.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "segundos",
                        color = NeuTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (!recordingMessage.isNullOrBlank()) {
                    Text(
                        text = recordingMessage,
                        color = NeuTextSecondary,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                // Primary Actions: Record Video & Pull + Live View (Direct)
                NeumorphicButton(
                    onClick = { onRecordAndPull(durationSeconds) },
                    enabled = target.isConnected && !isRecordingBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("action_record_pull_button")
                ) {
                    if (isRecordingBusy) {
                        CircularProgressIndicator(
                            color = NeuAccentCoral,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "GRAVANDO E BAIXANDO…",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Videocam,
                            contentDescription = null,
                            tint = if (target.isConnected) NeuError else NeuTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (target.isConnected) "GRAVAR VÍDEO E BAIXAR" else "CONECTE PARA GRAVAR",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (target.isConnected) NeuError else NeuTextMuted
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeumorphicButton(
                        onClick = { onLaunchLiveView(true) },
                        isOutlinedCoral = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("action_live_view_button")
                    ) {
                        Icon(Icons.Default.LiveTv, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("VISUALIZAR", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }

                    NeumorphicButton(
                        onClick = { onLaunchLiveView(false) },
                        isAccentCoral = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("action_remote_control_button")
                    ) {
                        Icon(Icons.Default.Smartphone, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("CONTROLAR", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }
            }
        }
    }
}
