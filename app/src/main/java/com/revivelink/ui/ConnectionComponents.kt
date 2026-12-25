package com.revivelink.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.revivelink.R
import com.revivelink.scrcpy.SessionState
import com.revivelink.ui.theme.NeuAccentCoral
import com.revivelink.ui.theme.NeuAccentCoralBorder
import com.revivelink.ui.theme.NeuAccentCoralLight
import com.revivelink.ui.theme.NeuBackground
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
import com.revivelink.update.ReleaseInfo
import com.revivelink.update.UpdateState

@Composable
fun CompactTopBar(
    selectedMode: ConnectionMode,
    isConnecting: Boolean,
    hasUpdateBadge: Boolean,
    onSelectMode: (ConnectionMode) -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDrawer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            // Coral-tinted Neumorphic App Badge
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .neumorphicRaised(
                        cornerRadius = 13.dp,
                        shadowOffset = 3.5.dp,
                        shadowBlur = 7.dp,
                        backgroundColor = NeuAccentCoralLight,
                        darkShadowColor = NeuAccentCoral.copy(alpha = 0.4f)
                    )
                    .clip(RoundedCornerShape(13.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(NeuAccentCoralLight, NeuAccentCoral)
                        )
                    )
                    .clickable(onClick = onOpenDrawer)
                    .testTag("top_bar_drawer_badge"),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.app_logo),
                    contentDescription = "Abrir menu",
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(7.dp))
                )
            }
            Spacer(modifier = Modifier.width(11.dp))
            Column {
                Text(
                    text = "ADB-STRAKER // ADB",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = NeuTextPrimary,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "ESPELHAMENTO E GRAVAÇÃO WI-FI / USB",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NeuTextMuted,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box {
                NeumorphicIconButton(
                    onClick = onOpenDrawer,
                    icon = Icons.Default.Menu,
                    contentDescription = "Abrir menu lateral",
                    isCircle = true,
                    visualSize = 36.dp,
                    iconSize = 18.dp,
                    modifier = Modifier.testTag("top_bar_menu_button")
                )
            }

            Box {
                NeumorphicIconButton(
                    onClick = onOpenAbout,
                    icon = Icons.Default.Settings,
                    contentDescription = "Sobre e atualizações",
                    isCircle = true,
                    visualSize = 36.dp,
                    iconSize = 18.dp,
                    modifier = Modifier.testTag("top_bar_settings_button")
                )
                if (hasUpdateBadge) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .align(Alignment.TopEnd)
                            .padding(1.dp)
                            .background(NeuSuccess, CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
fun ConnectionModeToggleBar(
    selectedMode: ConnectionMode,
    isConnecting: Boolean,
    onSelectMode: (ConnectionMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .neumorphicSunken(cornerRadius = 14.dp, backgroundColor = NeuBackground)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val modes = listOf(
            ConnectionMode.WIFI to "Wi-Fi",
            ConnectionMode.USB to "USB OTG",
            ConnectionMode.VPS to "VPS"
        )
        modes.forEach { (mode, label) ->
            val selected = selectedMode == mode
            val shape = RoundedCornerShape(11.dp)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 40.dp)
                    .then(
                        if (selected) {
                            Modifier.neumorphicRaised(
                                cornerRadius = 11.dp,
                                shadowOffset = 2.5.dp,
                                shadowBlur = 5.dp,
                                backgroundColor = NeuSurfaceBright
                            )
                        } else Modifier
                    )
                    .clip(shape)
                    .then(
                        if (selected) {
                            Modifier.border(1.2.dp, NeuAccentCoralBorder, shape)
                        } else Modifier
                    )
                    .clickable(enabled = !isConnecting) { onSelectMode(mode) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = when (mode) {
                        ConnectionMode.WIFI -> Icons.Default.Wifi
                        ConnectionMode.USB -> Icons.Default.Usb
                        else -> Icons.Default.Public
                    },
                    contentDescription = null,
                    tint = if (selected) NeuAccentCoral else NeuTextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                    color = if (selected) NeuAccentCoral else NeuTextSecondary
                )
            }
        }
    }
}

@Composable
fun QuickActionTile(
    icon: ImageVector,
    title: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    NeumorphicButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        cornerRadius = 14.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = NeuTextPrimary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = NeuTextPrimary,
            maxLines = 1
        )
    }
}

@Composable
fun QualityPresetRow(
    presets: List<StreamQualityPreset>,
    selectedPreset: StreamQualityPreset,
    enabled: Boolean,
    onSelect: (Int, StreamQualityPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "QUALIDADE DO STREAM",
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = NeuTextSecondary,
                letterSpacing = 0.6.sp
            )
            Text(
                text = selectedPreset.subtitle,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = NeuTextMuted
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .neumorphicSunken(cornerRadius = 13.dp, backgroundColor = NeuBackground)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            presets.forEachIndexed { index, preset ->
                val isSelected = preset == selectedPreset
                val shortLabel = preset.title.replace(" FPS", "").replace(" • ", "·")
                val shape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                        .then(
                            if (isSelected) {
                                Modifier.neumorphicRaised(
                                    cornerRadius = 10.dp,
                                    shadowOffset = 2.dp,
                                    shadowBlur = 4.dp,
                                    backgroundColor = NeuSurfaceBright
                                )
                            } else Modifier
                        )
                        .clip(shape)
                        .then(
                            if (isSelected) {
                                Modifier.border(1.2.dp, NeuAccentCoralBorder, shape)
                            } else Modifier
                        )
                        .clickable(enabled = enabled) { onSelect(index, preset) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = shortLabel,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (isSelected) NeuAccentCoral else NeuTextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun ScreenOffRow(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (checked) Icons.Default.VisibilityOff else Icons.Default.Visibility,
            contentDescription = null,
            tint = if (checked) NeuAccentCoral else NeuTextMuted,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "Desligar tela do alvo",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = NeuTextPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = { if (enabled) onCheckedChange(it) },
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

@Composable
fun ConnectActionButton(
    isConnecting: Boolean,
    isUsbMode: Boolean,
    canConnect: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    NeumorphicButton(
        onClick = onClick,
        enabled = !isConnecting && canConnect,
        isAccentCoral = true,
        cornerRadius = 16.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("primary_connect_button")
    ) {
        if (isConnecting) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "CONECTANDO…",
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp
            )
        } else {
            Icon(
                imageVector = if (isUsbMode) Icons.Default.Usb else Icons.Default.Bolt,
                contentDescription = null,
                tint = Color(0xFFFFF0A8),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isUsbMode) "CONECTAR VIA USB" else "CONECTAR / INICIAR",
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp
            )
        }
    }
}

@Composable
fun StatusDot(active: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(8.dp)
            .background(if (active) NeuSuccess else NeuTextMuted, CircleShape)
    )
}

@Composable
fun ConnectionStatusBanner(
    sessionState: SessionState,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = sessionState is SessionState.Connecting || sessionState is SessionState.Error,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        when (val state = sessionState) {
            is SessionState.Connecting -> {
                NeumorphicCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    cornerRadius = 14.dp,
                    shadowOffset = 2.5.dp,
                    shadowBlur = 5.dp,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = NeuAccentCoral,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = state.step,
                            color = NeuTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            is SessionState.Error -> {
                NeumorphicCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    cornerRadius = 14.dp,
                    shadowOffset = 2.5.dp,
                    shadowBlur = 5.dp,
                    backgroundColor = NeuErrorSoft,
                    borderColor = NeuError.copy(alpha = 0.35f),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "Erro",
                            tint = NeuError,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = state.message,
                            color = NeuError,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            else -> {}
        }
    }
}

@Composable
fun UpdateBanner(
    state: UpdateState,
    onDownload: (ReleaseInfo) -> Unit,
    onInstall: (java.io.File) -> Unit,
    onDismiss: (String) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (state) {
        is UpdateState.Available -> {
            NeumorphicCard(
                modifier = modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                shadowOffset = 3.dp,
                shadowBlur = 6.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Atualização disponível (${state.info.versionName})",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeuTextPrimary
                        )
                        Text(
                            text = "Toque para baixar a nova versão",
                            fontSize = 11.sp,
                            color = NeuTextMuted
                        )
                    }
                    TextButton(onClick = { onDismiss(state.info.versionName) }) {
                        Text("Depois", color = NeuTextMuted, fontSize = 12.sp)
                    }
                    NeumorphicButton(
                        onClick = { onDownload(state.info) },
                        isAccentCoral = true,
                        cornerRadius = 10.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Atualizar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        is UpdateState.Downloading -> {
            NeumorphicCard(
                modifier = modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                contentPadding = PaddingValues(14.dp)
            ) {
                Text(
                    text = "Baixando atualização… ${state.progressPercent}%",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NeuTextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { state.progressPercent / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = NeuAccentCoral,
                    trackColor = NeuSurfaceSunken
                )
            }
        }
        is UpdateState.ReadyToInstall -> {
            NeumorphicCard(
                modifier = modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                backgroundColor = NeuSuccessSoft,
                borderColor = NeuSuccess.copy(alpha = 0.35f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Atualização pronta para instalar",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeuTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    NeumorphicButton(
                        onClick = { onInstall(state.apkFile) },
                        isSuccessTint = true,
                        cornerRadius = 10.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Instalar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        is UpdateState.UpToDate -> {
            NeumorphicCard(
                modifier = modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Você já está na versão mais recente.",
                        fontSize = 12.sp,
                        color = NeuTextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onReset) {
                        Text("OK", color = NeuAccentCoral, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        is UpdateState.Error -> {
            NeumorphicCard(
                modifier = modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                backgroundColor = NeuErrorSoft,
                borderColor = NeuError.copy(alpha = 0.25f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.message,
                        fontSize = 12.sp,
                        color = NeuError,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onReset) {
                        Text("OK", color = NeuTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        else -> {}
    }
}
