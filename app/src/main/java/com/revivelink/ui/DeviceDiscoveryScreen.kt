package com.revivelink.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.revivelink.discovery.DiscoveredHostDevice
import com.revivelink.discovery.HostDiscoveryManager
import com.revivelink.ui.theme.NeuAccentCoral
import com.revivelink.ui.theme.NeuAccentCoralLight
import com.revivelink.ui.theme.NeuBackground
import com.revivelink.ui.theme.NeuBorderSoft
import com.revivelink.ui.theme.NeuCyanLive
import com.revivelink.ui.theme.NeuSuccess
import com.revivelink.ui.theme.NeuSurface
import com.revivelink.ui.theme.NeuSurfaceBright
import com.revivelink.ui.theme.NeuSurfaceSunken
import com.revivelink.ui.theme.NeuTextMuted
import com.revivelink.ui.theme.NeuTextPrimary
import com.revivelink.ui.theme.NeuTextSecondary
import kotlinx.coroutines.launch

@Composable
fun DeviceDiscoveryScreen(
    discoveryManager: HostDiscoveryManager,
    onDeviceSelected: (ip: String, port: Int, name: String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var networkInfo by remember { mutableStateOf(discoveryManager.getNetworkStatus()) }
    var isSearching by remember { mutableStateOf(false) }
    var discoveredDevices by remember { mutableStateOf<List<DiscoveredHostDevice>>(emptyList()) }
    var searchTriggered by remember { mutableStateOf(false) }

    fun triggerSearch() {
        if (isSearching) return
        isSearching = true
        searchTriggered = true
        networkInfo = discoveryManager.getNetworkStatus()
        coroutineScope.launch {
            val results = discoveryManager.searchHosts(timeoutMs = 2500)
            discoveredDevices = results
            isSearching = false
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "RadarTransition")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.48f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "PulseScale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "PulseAlpha"
    )

    Scaffold(containerColor = NeuBackground) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            // Top Bar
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
                    iconSize = 18.dp,
                    modifier = Modifier.testTag("discovery_back_button")
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Buscar Dispositivos",
                        color = NeuTextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Localizar hosts autorizados AdbStraker",
                        color = NeuTextMuted,
                        fontSize = 11.5.sp
                    )
                }

                NeumorphicIconButton(
                    onClick = { triggerSearch() },
                    enabled = !isSearching,
                    icon = Icons.Default.Refresh,
                    contentDescription = "Atualizar busca",
                    isCircle = true,
                    visualSize = 40.dp,
                    iconSize = 18.dp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Network Info Card
            NeumorphicCard(
                cornerRadius = 18.dp,
                shadowOffset = 4.dp,
                shadowBlur = 8.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeuCyanLive.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (networkInfo.isHotspotHost) Icons.Default.WifiTethering else Icons.Default.Wifi,
                            contentDescription = null,
                            tint = NeuCyanLive,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = networkInfo.ssid,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeuTextPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = networkInfo.subnet,
                            fontSize = 11.sp,
                            color = NeuTextMuted,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = networkInfo.localIp,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeuTextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(26.dp))

            // Tactile Neumorphic Coral Radar Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isSearching) {
                    Box(
                        modifier = Modifier
                            .size(118.dp)
                            .scale(pulseScale)
                            .background(NeuAccentCoral.copy(alpha = pulseAlpha), CircleShape)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(116.dp)
                        .neumorphicRaised(
                            cornerRadius = 58.dp,
                            shadowOffset = 6.dp,
                            shadowBlur = 14.dp,
                            backgroundColor = if (isSearching) NeuSurfaceSunken else NeuAccentCoral,
                            darkShadowColor = if (isSearching) NeuTextMuted.copy(alpha = 0.35f) else NeuAccentCoral.copy(alpha = 0.45f),
                            isCircle = true
                        )
                        .clip(CircleShape)
                        .then(
                            if (!isSearching) {
                                Modifier.background(
                                    Brush.linearGradient(listOf(NeuAccentCoralLight, NeuAccentCoral))
                                )
                            } else Modifier
                        )
                        .border(2.dp, NeuBorderSoft, CircleShape)
                        .clickable(enabled = !isSearching) { triggerSearch() }
                        .testTag("discovery_scan_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(
                                color = NeuAccentCoral,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "BUSCANDO",
                                color = NeuTextSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Radar,
                                contentDescription = "Buscar hosts",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "BUSCAR",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            NeumorphicSectionLabel(
                text = "HOSTS ENCONTRADOS",
                trailing = {
                    if (discoveredDevices.isNotEmpty()) {
                        NeumorphicStatusPill(
                            text = "${discoveredDevices.size} encontrado(s)",
                            dotColor = NeuSuccess
                        )
                    }
                }
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (discoveredDevices.isEmpty()) {
                NeumorphicCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(24.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = when {
                                isSearching -> "Procurando host AdbStraker…"
                                searchTriggered -> "Nenhum host encontrado"
                                else -> "Toque em BUSCAR para encontrar aparelhos"
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeuTextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Verifique se o serviço auxiliar está ativo no outro celular Android na mesma rede Wi-Fi ou Hotspot.",
                            fontSize = 12.sp,
                            color = NeuTextMuted,
                            textAlign = TextAlign.Center,
                            lineHeight = 17.sp
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        NeumorphicButton(
                            onClick = {
                                try {
                                    context.startActivity(Intent("android.settings.TETHER_SETTINGS"))
                                } catch (_: Throwable) {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                                    } catch (_: Throwable) {}
                                }
                            },
                            cornerRadius = 12.dp,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                tint = NeuTextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Configurações de Hotspot",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(discoveredDevices, key = { it.ip }) { device ->
                        NeumorphicCard(
                            cornerRadius = 18.dp,
                            shadowOffset = 4.dp,
                            shadowBlur = 8.dp,
                            backgroundColor = NeuSurfaceBright,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .neumorphicSunken(cornerRadius = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Smartphone,
                                        contentDescription = null,
                                        tint = NeuTextPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = device.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NeuTextPrimary,
                                        maxLines = 1
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StatusDot(active = true)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${device.ip}:${device.port} · ${device.latencyMs}ms",
                                            fontSize = 11.5.sp,
                                            color = NeuTextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                NeumorphicButton(
                                    onClick = { onDeviceSelected(device.ip, device.port, device.name) },
                                    isAccentCoral = true,
                                    cornerRadius = 11.dp,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "Conectar",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
