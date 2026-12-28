package com.revivelink.vps

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Registro LOCAL dos aparelhos já vistos no relé — os que foram conectados
 * por OTG/Wi-Fi/VPS aparecem SEMPRE na aba de acesso à distância, mesmo
 * offline (pedido explícito do dono). Estado vivo do relé + histórico local
 * são mesclados; data/hora são exibidas em MINÚSCULAS (formato pt-BR).
 *
 * A parte pura ([mergeDevices]/[DeviceRegistryStore.toDevices]) é testável
 * em JVM sem Android.
 */
object DeviceRegistry {

    /** Mescla a lista viva do relé com o histórico local (offline persiste). */
    fun mergeDevices(
        live: List<RelayDevice>,
        stored: List<RelayDevice>,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = 180L * 24 * 60 * 60 * 1000 // 180 dias
    ): List<RelayDevice> {
        val byId = LinkedHashMap<String, RelayDevice>()
        for (d in stored) {
            val age = d.lastSeen?.let { nowMs - it } ?: Long.MAX_VALUE
            if (age <= maxAgeMs) byId[d.device] = d
        }
        for (d in live) {
            val old = byId[d.device]
            byId[d.device] = RelayDevice(
                device = d.device,
                name = d.name.ifBlank { old?.name ?: d.device },
                online = d.online,
                busy = d.busy || (old?.busy ?: false),
                adb5555 = d.adb5555 ?: old?.adb5555,
                since = d.since ?: old?.since,
                lastSeen = d.lastSeen ?: old?.lastSeen
            )
        }
        // online primeiro; depois os mais recentes
        return byId.values.sortedWith(
            compareByDescending<RelayDevice> { it.online }
                .thenByDescending { it.lastSeen ?: 0L }
        )
    }

    /** «27 dez 2025, 17:43» — TUDO EM MINÚSCULAS, como o dono pediu. */
    fun formatLowercase(epochMs: Long?): String {
        if (epochMs == null || epochMs <= 0) return "sem registro"
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = epochMs
        val months = arrayOf("jan", "fev", "mar", "abr", "mai", "jun",
            "jul", "ago", "set", "out", "nov", "dez")
        val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
        val m = months[cal.get(java.util.Calendar.MONTH)]
        val y = cal.get(java.util.Calendar.YEAR)
        val hh = String.format("%02d", cal.get(java.util.Calendar.HOUR_OF_DAY))
        val mm = String.format("%02d", cal.get(java.util.Calendar.MINUTE))
        val suffix = " às $hh:$mm"
        return ("$d $m $y$suffix").lowercase()
    }
}

/** Persistência do histórico (SharedPreferences, JSON simples). */
class DeviceRegistryStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("adbstraker_devices", Context.MODE_PRIVATE)
    private val key = "registry_json"

    fun load(): List<RelayDevice> {
        val json = prefs.getString(key, null) ?: return emptyList()
        return DeviceRegistryStore.toDevices(json)
    }

    fun save(devices: List<RelayDevice>) {
        val arr = JSONArray()
        for (d in devices) {
            arr.put(JSONObject().apply {
                put("device", d.device)
                put("name", d.name)
                put("online", d.online)
                put("busy", d.busy)
                put("adb5555", d.adb5555 ?: JSONObject.NULL)
                put("since", d.since ?: JSONObject.NULL)
                put("last_seen", d.lastSeen ?: JSONObject.NULL)
            })
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    companion object {
        /** Parser puro (testável em JVM). */
        fun toDevices(json: String): List<RelayDevice> {
            val arr = try { JSONArray(json) } catch (_: Throwable) { return emptyList() }
            val out = mutableListOf<RelayDevice>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                fun epoch(field: String): Long? {
                    if (!o.has(field) || o.isNull(field)) return null
                    val v = o.optDouble(field, Double.NaN)
                    return if (v.isNaN() || v <= 0) null else (v * 1000).toLong()
                }
                out.add(
                    RelayDevice(
                        device = o.optString("device", ""),
                        name = o.optString("name", ""),
                        online = o.optBoolean("online", false),
                        busy = o.optBoolean("busy", false),
                        adb5555 = if (o.has("adb5555") && !o.isNull("adb5555"))
                            o.optBoolean("adb5555") else null,
                        since = epoch("since"),
                        lastSeen = epoch("last_seen")
                    )
                )
            }
            return out.filter { it.device.isNotBlank() }
        }
    }
}
