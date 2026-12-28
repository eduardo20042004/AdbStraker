package com.revivelink.host

import android.content.Context
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Cola Android do RelayCore: resolve ANDROID_ID/BuildConfig e publica os
 * estados para a tela de status do Helper. Todo o comportamento de rede
 * vive no RelayCore (JVM puro, testável contra um relé real).
 */
class RelayClient(
    private val context: Context,
    @Suppress("unused") private val scope: CoroutineScope,
    private val baseUrl: String = BuildConfig.VPS_RELAY_URL,
    private val relayToken: String = BuildConfig.VPS_RELAY_TOKEN,
    private val relayPubKeyB64: String = BuildConfig.VPS_RELAY_PUBKEY,
    private val adbPort: Int = 5555
) {
    private var core: RelayCore? = null

    fun start() {
        if (core != null) return
        val deviceId = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ANDROID_ID
        ) ?: "desconhecido"
        Companion.deviceIdShown.value = deviceId
        val name = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        Log.i(TAG, "RelayClient iniciado (base=$baseUrl, device=$deviceId)")
        core = RelayCore(
            deviceId = deviceId,
            name = name,
            baseUrl = baseUrl,
            token = relayToken,
            relayPubKeyB64 = relayPubKeyB64,
            adbPort = adbPort,
            opsProvider = AndroidOps(context),
            onStatusChange = { Companion.status.value = it },
            onAdbPortState = { Companion.adbPort5555.value = it }
        ).also { it.start() }
    }

    fun stop() {
        core?.stop()
        core = null
        Log.i(TAG, "RelayClient parado")
    }

    /** Estado do aparelho para as ops remotas — SÓ dados de sistema, nada pessoal. */
    private class AndroidOps(private val context: Context) : OpsProvider {
        override fun deviceInfo(): Map<String, String> = mapOf(
            "fabricante" to android.os.Build.MANUFACTURER,
            "modelo" to android.os.Build.MODEL,
            "android" to android.os.Build.VERSION.RELEASE,
            "sdk" to android.os.Build.VERSION.SDK_INT.toString(),
            "uptime_min" to (android.os.SystemClock.elapsedRealtime() / 60000L).toString()
        )

        override fun battery(): Map<String, String> {
            val bm = context.getSystemService(android.os.BatteryManager::class.java)
            val level = try {
                bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            } catch (_: Throwable) {
                -1
            }
            val charging = try {
                val st = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_STATUS)
                    ?: -1
                st == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                    st == android.os.BatteryManager.BATTERY_STATUS_FULL
            } catch (_: Throwable) {
                false
            }
            return mapOf(
                "nivel" to level.toString(),
                "carregando" to charging.toString()
            )
        }
    }

    companion object {
        private const val TAG = "RelayClient"

        /** Estado público para a tela de status do Helper. */
        val status: MutableStateFlow<String> = MutableStateFlow("parado")

        /** Último estado conhecido da porta ADB 5555 (null = não sondado). */
        val adbPort5555: MutableStateFlow<Boolean?> = MutableStateFlow(null)

        /** ID do aparelho usado no relé (ANDROID_ID). */
        val deviceIdShown: MutableStateFlow<String> = MutableStateFlow("")
    }
}
