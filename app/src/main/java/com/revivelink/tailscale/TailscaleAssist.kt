package com.revivelink.tailscale

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Lógica de decisão do assistente Tailscale (pura, testável).
 */
object AssistLogic {
    const val MAX_WAIT_MS = 45_000L
    const val PROBE_INTERVAL_MS = 2_000L
    const val PROBE_TIMEOUT_MS = 1_800

    /** Quantos ms ainda falta esperar dado o início do assist. */
    fun remainingWait(startedAtMs: Long, nowMs: Long): Long =
        (MAX_WAIT_MS - (nowMs - startedAtMs)).coerceAtLeast(0L)

    /** Continua esperando o túnel subir? */
    fun shouldKeepWaiting(startedAtMs: Long, nowMs: Long, reachable: Boolean): Boolean =
        !reachable && remainingWait(startedAtMs, nowMs) > 0L
}

/**
 * Faz o AdbStraker "puxar" o túnel Tailscale automaticamente no controlador:
 * abre o app Tailscale (instalado), espera o IP 100.x ficar alcançável e só
 * então conecta — sem o usuário tocar em nada além do botão Conectar.
 *
 * Não é possível embutir o tailscaled (SDK Go/gomobile + registro de nó
 * interativo) dentro do APK; o app oficial do Tailscale com login único
 * permanece necessário uma vez por aparelho. O Helper cuida do lado do alvo
 * (VPN sempre-ativa) para zerar o esforço manual.
 */
object TailscaleAssist {

    const val TAILSCALE_PACKAGE = "com.tailscale.ipn"

    fun isInstalled(context: Context): Boolean {
        return context.packageManager.getLaunchIntentForPackage(TAILSCALE_PACKAGE) != null
    }

    /** Abre o app Tailscale; true se o lançamento foi disparado. */
    fun launchTailscale(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(TAILSCALE_PACKAGE) ?: return false
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Abre a Play Store na página do Tailscale (fallback para instalar). */
    fun openStorePage(context: Context) {
        try {
            context.startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    android.net.Uri.parse("market://details?id=$TAILSCALE_PACKAGE")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Throwable) {
            try {
                context.startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://play.google.com/store/apps/details?id=$TAILSCALE_PACKAGE")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Throwable) {}
        }
    }

    /** Probe TCP direto (mesma técnica do DeviceMonitor). */
    suspend fun probe(ip: String, port: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), AssistLogic.PROBE_TIMEOUT_MS)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Espera o alvo ficar alcançável (até AssistLogic.MAX_WAIT_MS), abrindo o
     * app Tailscale se [launchIfDown]. Retorna true quando alcançável.
     */
    suspend fun awaitReachable(
        ip: String,
        port: Int,
        launchIfDown: Boolean,
        context: Context? = null
    ): Boolean {
        val started = System.currentTimeMillis()
        var launched = false
        while (true) {
            if (probe(ip, port)) return true
            if (!AssistLogic.shouldKeepWaiting(started, System.currentTimeMillis(), reachable = false)) {
                return false
            }
            if (launchIfDown && !launched && context != null) {
                launched = launchTailscale(context)
            }
            delay(AssistLogic.PROBE_INTERVAL_MS)
        }
    }
}
