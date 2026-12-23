package com.revivelink.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.revivelink.adb.AdbMdnsDiscovery
import com.revivelink.adb.AdbPairingManager
import com.revivelink.adb.PairingState
import com.revivelink.ui.theme.NeuAccentCoral
import com.revivelink.ui.theme.NeuBackground
import com.revivelink.ui.theme.NeuError
import com.revivelink.ui.theme.NeuErrorSoft
import com.revivelink.ui.theme.NeuSuccess
import com.revivelink.ui.theme.NeuSuccessSoft
import com.revivelink.ui.theme.NeuSurfaceBright
import com.revivelink.ui.theme.NeuSurfaceSunken
import com.revivelink.ui.theme.NeuTextMuted
import com.revivelink.ui.theme.NeuTextPrimary
import com.revivelink.ui.theme.NeuTextSecondary
import kotlinx.coroutines.launch

@Composable
fun WirelessPairingDialog(
    pairingManager: AdbPairingManager,
    initialIp: String,
    onDismiss: () -> Unit,
    onPairSuccess: (pairedIp: String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val pairingState by pairingManager.state.collectAsState()

    var isQrMode by remember { mutableStateOf(true) }
    var qrAttemptNonce by remember { mutableIntStateOf(0) }
    var qrCredentials by remember { mutableStateOf(AdbMdnsDiscovery.generateQrCredentials()) }

    var pairingIp by remember { mutableStateOf(initialIp) }
    var pairingPortText by remember { mutableStateOf("") }
    var pairingCodeText by remember { mutableStateOf("") }
    var wirelessPortText by remember { mutableStateOf("") }

    val isPairing = pairingState is PairingState.Pairing

    LaunchedEffect(isQrMode, qrAttemptNonce) {
        if (isQrMode) {
            val creds = AdbMdnsDiscovery.generateQrCredentials()
            qrCredentials = creds
            pairingManager.pairViaQr(creds.first, creds.second)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pairingManager.resetState()
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isPairing) {
                pairingManager.resetState()
                onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        NeumorphicCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            cornerRadius = 24.dp,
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Wifi,
                            contentDescription = null,
                            tint = NeuAccentCoral,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Pareamento sem Fio",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = NeuTextPrimary
                        )
                    }
                    NeumorphicIconButton(
                        onClick = {
                            if (!isPairing) {
                                pairingManager.resetState()
                                onDismiss()
                            }
                        },
                        icon = Icons.Default.Close,
                        contentDescription = "Fechar janela de pareamento",
                        visualSize = 34.dp,
                        iconSize = 17.dp
                    )
                }

                // Mode toggle
                NeumorphicSegmentedControl(
                    options = listOf(true, false),
                    selectedOption = isQrMode,
                    labelProvider = { if (it) "QR Code" else "Código PIN" },
                    onSelect = { wantQr ->
                        if (wantQr != isQrMode) {
                            pairingManager.resetState()
                            isQrMode = wantQr
                        }
                    }
                )

                if (isQrMode) {
                    Text(
                        text = "No aparelho alvo:\nOpções do desenvolvedor → Depuração sem fio → Parear com QR code",
                        fontSize = 11.5.sp,
                        color = NeuTextSecondary,
                        lineHeight = 16.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )

                    val qrPayload = remember(qrCredentials) {
                        AdbMdnsDiscovery.buildAdbWifiQrPayload(qrCredentials.first, qrCredentials.second)
                    }
                    val qrBitmap = remember(qrPayload) {
                        QrCodeGenerator.generateQrBitmap(qrPayload, 512)
                    }

                    if (qrBitmap != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .neumorphicRaised(
                                    cornerRadius = 18.dp,
                                    shadowOffset = 4.dp,
                                    shadowBlur = 8.dp,
                                    backgroundColor = Color.White
                                )
                                .clip(RoundedCornerShape(18.dp))
                                .border(1.dp, Color.White, RoundedCornerShape(18.dp))
                                .padding(12.dp)
                        ) {
                            Image(
                                bitmap = qrBitmap,
                                contentDescription = "QR Code de Depuração sem fio",
                                modifier = Modifier.size(190.dp)
                            )
                        }
                    }

                    if (pairingState is PairingState.Error) {
                        NeumorphicButton(
                            onClick = { qrAttemptNonce++ },
                            isOutlinedCoral = true,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Gerar novo QR", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Text(
                        text = "1. Ative 'Depuração sem fio' no aparelho alvo.\n2. Toque em 'Parear dispositivo com código'.\n3. Digite o IP, porta de pareamento e PIN de 6 dígitos:",
                        fontSize = 11.5.sp,
                        color = NeuTextSecondary,
                        lineHeight = 16.sp
                    )

                    NeumorphicTextField(
                        value = pairingIp,
                        onValueChange = { pairingIp = it },
                        placeholder = "Endereço IP do dispositivo",
                        enabled = !isPairing,
                        modifier = Modifier.testTag("pairing_ip_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeumorphicTextField(
                            value = pairingPortText,
                            onValueChange = { pairingPortText = it.filter { ch -> ch.isDigit() }.take(5) },
                            placeholder = "Porta",
                            enabled = !isPairing,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pairing_port_input")
                        )
                        NeumorphicTextField(
                            value = pairingCodeText,
                            onValueChange = { pairingCodeText = it.filter { ch -> ch.isDigit() }.take(6) },
                            placeholder = "PIN 6 dígitos",
                            enabled = !isPairing,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pairing_code_input")
                        )
                    }

                    NeumorphicTextField(
                        value = wirelessPortText,
                        onValueChange = { wirelessPortText = it.filter { ch -> ch.isDigit() }.take(5) },
                        placeholder = "Porta sem fio (opcional)",
                        enabled = !isPairing,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }

                when (val st = pairingState) {
                    is PairingState.Pairing -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeuSurfaceSunken)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                color = NeuAccentCoral,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(st.message, fontSize = 11.5.sp, color = NeuTextPrimary)
                        }
                    }
                    is PairingState.Success -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeuSuccessSoft)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeuSuccess, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(st.message, fontSize = 11.5.sp, color = NeuTextPrimary)
                        }
                    }
                    is PairingState.Error -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeuErrorSoft)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = NeuError, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(st.error, fontSize = 11.5.sp, color = NeuError)
                        }
                    }
                    else -> {}
                }

                // Footer actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeumorphicButton(
                        onClick = {
                            pairingManager.resetState()
                            onDismiss()
                        },
                        enabled = !isPairing,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 10.dp)
                    ) {
                        Text("Fechar", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = NeuTextSecondary)
                    }

                    if (pairingState is PairingState.Success) {
                        NeumorphicButton(
                            onClick = {
                                val pairedIp = (pairingState as PairingState.Success).ip
                                pairingManager.resetState()
                                onPairSuccess(pairedIp)
                            },
                            isSuccessTint = true,
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("pairing_connect_now_button"),
                            contentPadding = PaddingValues(vertical = 10.dp)
                        ) {
                            Text("Conectar agora", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    } else if (!isQrMode) {
                        NeumorphicButton(
                            onClick = {
                                val pPort = pairingPortText.toIntOrNull() ?: 0
                                val wPort = wirelessPortText.toIntOrNull() ?: 0
                                coroutineScope.launch {
                                    pairingManager.pairAndActivate(
                                        targetIp = pairingIp.trim(),
                                        pairingPort = pPort,
                                        pairingCode = pairingCodeText.trim(),
                                        connectPort = wPort
                                    )
                                }
                            },
                            enabled = !isPairing && pairingIp.isNotBlank() && pairingPortText.isNotBlank() && pairingCodeText.length == 6,
                            isAccentCoral = true,
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("pairing_submit_button"),
                            contentPadding = PaddingValues(vertical = 10.dp)
                        ) {
                            Text("Parear", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    }
}
