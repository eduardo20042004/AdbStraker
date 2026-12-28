package com.revivelink.vps

import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** Dispositivo visível no relé VPS (presença à la RustDesk: online/offline + last_seen). */
data class RelayDevice(
    val device: String,
    val name: String,
    val online: Boolean,
    val busy: Boolean = false,
    val adb5555: Boolean? = null,
    val since: Long? = null,
    val lastSeen: Long? = null
)

/**
 * Cliente da API da InstaBox (https://api.instabox.sh) usado pelo app para
 * iniciar a máquina e mantê-la acordada (activity lease) durante as sessões,
 * e para ler a lista de dispositivos do relé.
 */
object InstaBoxClient {
    private const val TAG = "InstaBoxClient"
    const val API_BASE = "https://api.instabox.sh"
    const val LEASE_ID = "adbstraker-relay-keepalive"

    // ---------- parsers puros (testados) ----------

    fun machineStateFromJson(json: String): String? =
        try { JSONObject(json).optString("state", "") } catch (_: Throwable) { "" }.takeIf { it.isNotBlank() }

    fun operationStateFromJson(json: String): String? =
        try { JSONObject(json).optString("state", "") } catch (_: Throwable) { "" }.takeIf { it.isNotBlank() }

    fun machineIdFromStartResponse(json: String): String? =
        try { JSONObject(json).optString("id", "") } catch (_: Throwable) { "" }.takeIf { it.isNotBlank() }

    fun devicesFromJson(json: String): List<RelayDevice> {
        val arr = try { JSONObject(json).optJSONArray("devices") } catch (_: Throwable) { null }
        if (arr == null) return emptyList()
        val out = mutableListOf<RelayDevice>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            fun epoch(field: String): Long? {
                val v = o.optDouble(field, Double.NaN)
                return if (v.isNaN() || v <= 0) null else (v * 1000).toLong()
            }
            out.add(
                RelayDevice(
                    device = o.optString("device", ""),
                    name = o.optString("name", o.optString("device", "")),
                    online = o.optBoolean("online", false),
                    busy = o.optBoolean("busy", false),
                    adb5555 = if (o.has("adb5555")) o.optBoolean("adb5555") else null,
                    since = epoch("since"),
                    lastSeen = epoch("last_seen")
                )
            )
        }
        return out.filter { it.device.isNotBlank() }
    }

    // ---------- HTTP ----------

    private fun request(
        method: String,
        urlStr: String,
        apiKey: String? = null,
        body: String? = null,
        timeoutMs: Int = 15_000
    ): String? {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        if (apiKey != null) {
            conn.setRequestProperty("X-API-Key", apiKey)
            if (method != "GET") {
                conn.setRequestProperty("Idempotency-Key", UUID.randomUUID().toString())
            }
        }
        if (body != null) {
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        return try {
            conn.inputStream.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            }
        } catch (_: Throwable) {
            try {
                conn.errorStream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }
            } catch (_: Throwable) {
                null
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Estado atual da máquina ("running", "suspended", "stopped"...). */
    fun machineState(machineId: String, apiKey: String): String? {
        val json = request("GET", "$API_BASE/v1/machines/$machineId", apiKey) ?: return null
        return machineStateFromJson(json)
    }

    /** Inicia a máquina (de pausada/parada) e espera ficar running. */
    fun startMachine(machineId: String, apiKey: String, maxWaitMs: Long = 90_000): Boolean {
        val startJson = request(
            "POST",
            "$API_BASE/v1/machines/$machineId/start",
            apiKey,
            body = "{}"
        ) ?: return false
        val opId = machineIdFromStartResponse(startJson) ?: return false
        val deadline = System.currentTimeMillis() + maxWaitMs
        while (System.currentTimeMillis() < deadline) {
            val opJson = request(
                "GET",
                "$API_BASE/v1/operations/$opId?wait=10s",
                apiKey,
                timeoutMs = 20_000
            ) ?: return false
            when (operationStateFromJson(opJson)) {
                "succeeded" -> return true
                "failed" -> return false
            }
            Thread.sleep(2_000)
        }
        return false
    }

    /** Garante máquina rodando; devolve o estado final conhecido. */
    fun ensureMachineRunning(machineId: String, apiKey: String): String {
        val st = machineState(machineId, apiKey)
        if (st == "running") return st
        return if (startMachine(machineId, apiKey)) "running" else (st ?: "unknown")
    }

    /** Renova o activity lease que impede a auto-pausa de 30 min. */
    fun renewLease(machineId: String, apiKey: String, ttlSeconds: Int = 3600): Boolean {
        val out = request(
            "PUT",
            "$API_BASE/v1/machines/$machineId/activity-leases/$LEASE_ID",
            apiKey,
            body = "{\"ttlSeconds\":$ttlSeconds}"
        )
        return out != null
    }

    /** Lista de dispositivos atualmente registrados no relé. */
    fun relayDevices(relayHttpUrl: String): List<RelayDevice> {
        val json = request("GET", relayHttpUrl.trimEnd('/') + "/devices", timeoutMs = 12_000)
        return if (json == null) emptyList() else devicesFromJson(json)
    }
}
