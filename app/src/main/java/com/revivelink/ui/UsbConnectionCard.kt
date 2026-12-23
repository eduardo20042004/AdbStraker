package com.revivelink.ui

import android.hardware.usb.UsbDevice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.revivelink.ui.theme.NeuAmber
import com.revivelink.ui.theme.NeuBorderSoft
import com.revivelink.ui.theme.NeuError
import com.revivelink.ui.theme.NeuErrorSoft
import com.revivelink.ui.theme.NeuSuccess
import com.revivelink.ui.theme.NeuSuccessSoft
import com.revivelink.ui.theme.NeuSurfaceBright
import com.revivelink.ui.theme.NeuTextMuted
import com.revivelink.ui.theme.NeuTextPrimary
import com.revivelink.ui.theme.NeuTextSecondary
import com.revivelink.usb.UsbAdbManager

@Composable
fun UsbConnectionCard(
    discoveredUsbDevice: UsbAdbManager.DiscoveredAdbDevice?,
    isConnecting: Boolean,
    isSwitchingToWireless: Boolean,
    switchStatusMessage: String?,
    switchStatusIsError: Boolean,
    onRefresh: () -> Unit,
    onRequestPermission: (UsbDevice) -> Unit,
    onSwitchToWireless: () -> Unit,
    onOpenCompanionDeploy: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        NeumorphicCard(
            cornerRadius = 16.dp,
            shadowOffset = 3.dp,
            shadowBlur = 6.dp,
            backgroundColor = if (discoveredUsbDevice != null) NeuSuccessSoft else NeuSurfaceBright,
            borderColor = if (discoveredUsbDevice != null) NeuSuccess.copy(alpha = 0.4f) else NeuBorderSoft,
            contentPadding = PaddingValues(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Usb,
                        contentDescription = null,
                        tint = if (discoveredUsbDevice != null) NeuSuccess else NeuTextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (discoveredUsbDevice != null) {
                            discoveredUsbDevice.device.productName ?: "Dispositivo USB ADB"
                        } else {
                            "Nenhum dispositivo USB detectado"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = NeuTextPrimary
                    )
                }

                NeumorphicIconButton(
                    onClick = onRefresh,
                    icon = Icons.Default.Refresh,
                    contentDescription = "Buscar USB",
                    isCircle = true,
                    visualSize = 34.dp,
                    iconSize = 16.dp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (discoveredUsbDevice != null) {
                if (discoveredUsbDevice.hasPermission) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = NeuSuccess,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Pronto para espelhar via cabo USB (OTG direto)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = NeuSuccess
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    NeumorphicButton(
                        onClick = onSwitchToWireless,
                        enabled = !isSwitchingToWireless && !isConnecting,
                        isSuccessTint = true,
                        cornerRadius = 12.dp,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        if (isSwitchingToWireless) {
                            CircularProgressIndicator(
                                color = NeuSuccess,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Ativando porta 5555…",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = "Configurar Wi-Fi (porta 5555) e salvar IP",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Nota do Android: a porta TCP/IP 5555 fica ativa em memória até reiniciar o aparelho alvo.",
                        fontSize = 10.5.sp,
                        color = NeuTextMuted,
                        lineHeight = 14.sp
                    )

                    if (onOpenCompanionDeploy != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        NeumorphicButton(
                            onClick = onOpenCompanionDeploy,
                            enabled = !isSwitchingToWireless && !isConnecting,
                            isOutlinedCoral = true,
                            cornerRadius = 12.dp,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Instalar Helper / APK via USB",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    NeumorphicButton(
                        onClick = { onRequestPermission(discoveredUsbDevice.device) },
                        isOutlinedCoral = true,
                        cornerRadius = 12.dp,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Conceder permissão USB",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeuAmber
                        )
                    }
                }
            } else {
                Text(
                    text = "Conecte o aparelho alvo com um cabo Tipo-C / OTG de dados e ative a Depuração USB. O IP Wi-Fi será salvo automaticamente ao conectar.",
                    fontSize = 11.5.sp,
                    color = NeuTextMuted,
                    lineHeight = 16.sp
                )
            }
        }

        if (switchStatusMessage != null) {
            NeumorphicCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                cornerRadius = 12.dp,
                shadowOffset = 2.dp,
                shadowBlur = 4.dp,
                backgroundColor = if (switchStatusIsError) NeuErrorSoft else NeuSuccessSoft,
                borderColor = if (switchStatusIsError) NeuError.copy(alpha = 0.35f) else NeuSuccess.copy(alpha = 0.35f),
                contentPadding = PaddingValues(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (switchStatusIsError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (switchStatusIsError) NeuError else NeuSuccess,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = switchStatusMessage,
                        color = if (switchStatusIsError) NeuError else NeuTextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
