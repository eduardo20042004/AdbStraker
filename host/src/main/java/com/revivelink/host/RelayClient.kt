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
            adbPort = adbPort,
            onStatusChange = { Companion.status.value = it },
            onAdbPortState = { Companion.adbPort5555.value = it }
        ).also { it.start() }
    }

    fun stop() {
        core?.stop()
        core = null
        Log.i(TAG, "RelayClient parado")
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
