package com.revivelink.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.revivelink.tailscale.TailscaleClient
import com.revivelink.tailscale.TailscaleAssist
import com.revivelink.tailscale.TailscaleGate
import com.revivelink.tailscale.TailscaleDevice
import com.revivelink.tailscale.TailscaleParsers
import com.revivelink.ui.theme.NeuAccentCoral
import com.revivelink.ui.theme.NeuBorderSoft
import com.revivelink.ui.theme.NeuBackground
import com.revivelink.ui.theme.NeuCyanLive
import com.revivelink.ui.theme.NeuDivider
import com.revivelink.ui.theme.NeuAccentCoralSoft
import com.revivelink.ui.theme.NeuSuccess
import com.revivelink.ui.theme.NeuSuccessSoft
import com.revivelink.ui.theme.NeuSurfaceBright
import com.revivelink.ui.theme.NeuSurfaceSunken
import com.revivelink.ui.theme.NeuTextMuted
import com.revivelink.ui.theme.NeuTextPrimary
import com.revivelink.ui.theme.NeuTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tailscale integration screen: configure the API key once, fetch the tailnet
 * device list, and connect to any phone over its 100.x address (works over the
 * internet as long as both devices run the Tailscale VPN).
 */
@Composable
fun TailscaleScreen(
    onConnect: (ip: String, port: Int, deviceName: String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val sharedPrefs = remember { context.getSharedPreferences("AdbStrakerPrefs", android.content.Context.MODE_PRIVATE) }
    val client = remember { TailscaleClient() }

    var unlocked by remember { mutableStateOf(sharedPrefs.getBoolean("ts_gate_unlocked", false)) }
    var gatePassword by remember { mutableStateOf("") }
    var gateError by remember { mutableStateOf<String?>(null) }
    var autoRefreshTick by remember { mutableStateOf(0) }

    var apiKey by remember {
        mutableStateOf(sharedPrefs.getString("tailscale_api_key", "") ?: "")
    }

    var tailnet by remember {
        mutableStateOf(sharedPrefs.getString("tailscale_tailnet", "-") ?: "-")
    }
    var targetPort by remember { mutableStateOf(sharedPrefs.getString("tailscale_port", "5555") ?: "5555") }

    var devices by remember { mutableStateOf<List<TailscaleDevice>>(emptyList()) }
    var isFetching by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var selectedDevice by remember { mutableStateOf<TailscaleDevice?>(null) }

    suspend fun fetchDevicesInternal(silent: Boolean = false) {
        if (!silent) isFetching = true
        statusMessage = null
        val result = client.fetchDevices(apiKey, tailnet)
        isFetching = false
        if (result.devices.isNotEmpty()) {
            devices = result.devices
            statusIsError = false
            statusMessage = "${result.devices.size} dispositivo(s) no tailnet — atualizado automaticamente"
            if (apiKey.isNotBlank()) {
                sharedPrefs.edit()
                    .putString("tailscale_api_key", apiKey.trim())
                    .putString("tailscale_tailnet", tailnet.trim().ifBlank { "-" })
                    .apply()
            }
        } else if (!silent) {
            statusIsError = true
            statusMessage = result.message ?: "Nenhum dispositivo retornado"
        }
    }

    // Auto-fetch: configured natively — no manual step needed after the gate
    LaunchedEffect(unlocked) {
        if (unlocked && devices.isEmpty() && !isFetching) {
            if (client.hasEmbeddedClient() || apiKey.isNotBlank()) {
                fetchDevicesInternal()
            }
        }
    }

    // Auto-refresh every 60 s while the screen is open (live online/offline)
    LaunchedEffect(unlocked, autoRefreshTick) {
        if (unlocked && (client.hasEmbeddedClient() || apiKey.isNotBlank())) {
            if (autoRefreshTick > 0) fetchDevicesInternal(silent = true)
            delay(60_000L)
            autoRefreshTick++
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NeuBackground)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NeumorphicIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Voltar",
                    visualSize = 38.dp,
                    iconSize = 18.dp,
                    cornerRadius = 11.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Tailscale — Acesso à Distância",
                    color = NeuTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // ---- Chave de acesso (pedida apenas na primeira utilização) ----
        if (!unlocked) {
            NeumorphicCard(
                cornerRadius = 20.dp,
                shadowOffset = 4.dp,
                shadowBlur = 8.dp,
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "CHAVE DE ACESSO",
                    color = NeuTextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "A seção Tailscale é protegida: só o dono deste AdbStraker pode usá-la. Digite a chave de acesso uma única vez.",
                    color = NeuTextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                NeumorphicTextField(
                    value = gatePassword,
                    onValueChange = { gatePassword = it; gateError = null },
                    placeholder = "chave de acesso",
                    leadingIcon = Icons.Default.Key,
                    modifier = Modifier.fillMaxWidth()
                )
                gateError?.let { err ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = err, color = NeuAccentCoral, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.height(12.dp))
                NeumorphicButton(
                    onClick = {
                        if (TailscaleGate.verify(gatePassword)) {
                            unlocked = true
                            sharedPrefs.edit().putBoolean("ts_gate_unlocked", true).apply()
                            gatePassword = ""
                        } else {
                            gateError = "Chave incorreta. Tente novamente."
                        }
                    },
                    isAccentCoral = true,
                    cornerRadius = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Desbloquear", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        } else {
            NeumorphicCard(
                cornerRadius = 20.dp,
                shadowOffset = 4.dp,
                shadowBlur = 8.dp,
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "ASSISTENTE TAILSCALE",
                        color = NeuTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp
                    )
                    NeumorphicStatusPill(
                        text = if (TailscaleAssist.isInstalled(context)) "APP OK" else "FALTA APP",
                        dotColor = if (TailscaleAssist.isInstalled(context)) NeuSuccess else NeuAccentCoral,
                        backgroundColor = if (TailscaleAssist.isInstalled(context)) NeuSuccessSoft else NeuAccentCoralSoft
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "O túnel vem do app oficial do Tailscale (1 login por aparelho — embutir o tailscaled num APK não é possível). Este assistente abre o Tailscale sozinho e espera o túnel subir antes de conectar. No aparelho quebrado, o Helper define a VPN do Tailscale como SEMPRE ATIVA: o túnel sobe no boot sem tocar na tela.",
                    color = NeuTextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Atenção: o Android só permite UMA VPN ativa por vez — se você usa outra VPN no controlador, o túnel 100.x não sobe junto.",
                    color = NeuAccentCoral,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    NeumorphicButton(
                        onClick = {
                            if (TailscaleAssist.isInstalled(context)) {
                                TailscaleAssist.launchTailscale(context)
                            } else {
                                TailscaleAssist.openStorePage(context)
                            }
                        },
                        isOutlinedCoral = !TailscaleAssist.isInstalled(context),
                        cornerRadius = 12.dp,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                    ) {
                        Text(
                            if (TailscaleAssist.isInstalled(context)) "Abrir Tailscale" else "Instalar Tailscale",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }


        NeumorphicCard(
            cornerRadius = 20.dp,
            shadowOffset = 4.dp,
            shadowBlur = 8.dp,
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "CONFIGURAÇÃO ÚNICA",
                color = NeuTextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "1. Instale o app Tailscale nos DOIS celulares e entre na mesma conta.\n" +
                    "2. Crie uma chave de API em login.tailscale.com/admin/settings/api.\n" +
                    "3. Cole a chave abaixo uma única vez — o AdbStraker lista todos os seus dispositivos automaticamente.\n" +
                    "4. No alvo, ative a porta 5555 uma vez (USB ou 'tcpip 5555'). Depois conecte de qualquer lugar do mundo.",
                color = NeuTextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )
        }

        NeumorphicCard(
            cornerRadius = 20.dp,
            shadowOffset = 4.dp,
            shadowBlur = 8.dp,
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "CHAVE DA API",
                color = NeuTextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            NeumorphicTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                placeholder = "tskey-api-…",
                enabled = !isFetching,
                leadingIcon = Icons.Default.Key,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "TAILNET (deixe '-' para a sua padrão)",
                color = NeuTextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            NeumorphicTextField(
                value = tailnet,
                onValueChange = { tailnet = it },
                placeholder = "-",
                enabled = !isFetching,
                leadingIcon = Icons.Default.Public,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))
            NeumorphicButton(
                onClick = {
                    if (!TailscaleParsers.validateApiKey(apiKey)) {
                        statusIsError = true
                        statusMessage = "Chave inválida: use uma chave no formato tskey-api-…"
                        return@NeumorphicButton
                    }
                    coroutineScope.launch { fetchDevicesInternal() }
                },
                isAccentCoral = true,
                enabled = !isFetching,
                cornerRadius = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isFetching) {
                    CircularProgressIndicator(color = androidx.compose.ui.graphics.Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Consultando API…", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (devices.isEmpty()) "Buscar dispositivos do tailnet" else "Atualizar dispositivos", fontWeight = FontWeight.Bold)
                }
            }

            statusMessage?.let { msg ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = msg,
                    color = if (statusIsError) NeuAccentCoral else NeuSuccess,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (devices.isNotEmpty()) {
            NeumorphicSectionLabel(text = "DISPOSITIVOS NO TAILNET (TOQUE PARA CONECTAR)")

            devices.forEach { device ->
                val ip = device.preferredIp
                val selected = selectedDevice?.id == device.id
                NeumorphicCard(
                    cornerRadius = 16.dp,
                    shadowOffset = 3.dp,
                    shadowBlur = 6.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = ip != null) { selectedDevice = device }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (device.online) NeuCyanLive else NeuTextMuted)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = device.displayLabel(),
                                color = NeuTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = buildString {
                                    append(ip ?: "sem IP 100.x")
                                    if (!device.online && device.lastSeen.isNotBlank()) {
                                        append(" · visto em ${device.lastSeen.take(10)}")
                                    }
                                },
                                color = NeuTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        if (selected) {
                            Text(
                                text = "SELEC.",
                                color = NeuAccentCoral,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            selectedDevice?.let { dev ->
                val ip = dev.preferredIp
                if (ip != null) {
                    NeumorphicCard(
                        cornerRadius = 20.dp,
                        shadowOffset = 4.dp,
                        shadowBlur = 8.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "CONECTAR A ${dev.name.substringBefore('.')}",
                            color = NeuTextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "IP: $ip",
                            color = NeuTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Porta ADB do alvo (padrão 5555)",
                            color = NeuTextSecondary,
                            fontSize = 11.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        NeumorphicTextField(
                            value = targetPort,
                            onValueChange = { targetPort = it.filter { ch -> ch.isDigit() }.take(5) },
                            placeholder = "5555",
                            leadingIcon = Icons.Default.Smartphone,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        NeumorphicButton(
                            onClick = {
                                val port = targetPort.toIntOrNull() ?: 5555
                                sharedPrefs.edit().putString("tailscale_port", port.toString()).apply()
                                coroutineScope.launch {
                                    statusIsError = false
                                    statusMessage = "Assistente: abrindo Tailscale e aguardando o túnel $ip:$port…"
                                    val ok = TailscaleAssist.awaitReachable(
                                        ip = ip,
                                        port = port,
                                        launchIfDown = true,
                                        context = context
                                    )
                                    if (ok) {
                                        statusMessage = null
                                        onConnect(ip, port, dev.name.substringBefore('.'))
                                    } else {
                                        statusIsError = true
                                        statusMessage = "Túnel não subiu em 45s. Abra o Tailscale e confirme o login/VPN em ambos os aparelhos."
                                    }
                                }
                            },
                            isAccentCoral = true,
                            cornerRadius = 14.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Default.Smartphone, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Conectar por Tailscale", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        }
    }
}
