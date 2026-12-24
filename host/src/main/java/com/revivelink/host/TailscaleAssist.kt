package com.revivelink.host

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log

/**
 * Prepara o túnel Tailscale no aparelho controlado SEM tocar na tela:
 * - define o Tailscale como VPN "Sempre ativa" (WRITE_SECURE_SETTINGS), para
 *   o túnel subir sozinho no boot;
 * - abre o app Tailscale uma única vez (primeira configuração consentida
 *   pelo usuário via espelhamento);
 * - lembra os IPs dos controladores que o descobriram na rede.
 *
 * Embutir o tailscaled (SDK Go/gomobile + registro de nó interativo) dentro
 * do Helper não é viável; o app oficial do Tailscale com login único continua
 * necessário, e o Helper automatiza todo o resto.
 */
object TailscaleAssist {

    private const val TAG = "TailscaleAssist"
    private const val PREFS = "HostPrefs"
    const val TAILSCALE_PACKAGE = "com.tailscale.ipn"

    fun isInstalled(context: Context): Boolean {
        return context.packageManager.getLaunchIntentForPackage(TAILSCALE_PACKAGE) != null
    }

    /** Abre o Tailscale (chamado no máximo uma vez por instalação do Helper). */
    fun openTailscaleOnce(context: Context) {
        if (!isInstalled(context)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("ts_auto_opened", false)) return
        try {
            val intent = context.packageManager
                .getLaunchIntentForPackage(TAILSCALE_PACKAGE)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent != null) {
                context.startActivity(intent)
                prefs.edit().putBoolean("ts_auto_opened", true).apply()
                Log.i(TAG, "Tailscale aberto para primeira configuração")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Falha ao abrir Tailscale: ${t.message}")
        }
    }

    /**
     * Define o Tailscale como VPN Sempre Ativa (sobrevive a reboots). Guardado
     * por preferência para nunca roubar o slot de VPN de outro app do usuário.
     */
    fun enforceAlwaysOnVpn(context: Context) {
        if (!isInstalled(context)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("tailscale_always_on", true)) return
        if (context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.d(TAG, "WRITE_SECURE_SETTINGS ausente; VPN sempre-ativa não aplicada.")
            return
        }
        try {
            val cr = context.contentResolver
            val current = Settings.Secure.getString(cr, "always_on_vpn_app")
            if (current != TAILSCALE_PACKAGE) {
                Settings.Secure.putString(cr, "always_on_vpn_app", TAILSCALE_PACKAGE)
                Settings.Secure.putInt(cr, "always_on_vpn", 1)
                Log.i(TAG, "Tailscale definido como VPN sempre-ativa")
            } else if (Settings.Secure.getInt(cr, "always_on_vpn", 0) != 1) {
                Settings.Secure.putInt(cr, "always_on_vpn", 1)
                Log.i(TAG, "always_on_vpn reativado para Tailscale")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Falha ao definir VPN sempre-ativa: ${t.message}")
        }
    }

    /** Lembra o último controlador que descobriu este aparelho (diagnóstico). */
    fun rememberControllerIp(context: Context, ip: String) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString("last_controller_ip", ip).apply()
        } catch (_: Throwable) {}
    }

    /** Último controlador visto (para a notificação do Helper). */
    fun lastControllerIp(context: Context): String {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("last_controller_ip", null) ?: "—"
        } catch (_: Throwable) {
            "—"
        }
    }
}
