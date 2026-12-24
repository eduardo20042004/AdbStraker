package com.revivelink.tailscale

import com.revivelink.data.AppLogBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

data class TailscaleDevice(
    val id: String,
    val name: String,
    val os: String,
    val online: Boolean,
    val addresses: List<String>,
    val lastSeen: String = ""
) {
    /** Preferred connectable IP: Tailscale 100.x first, then any other. */
    val preferredIp: String?
        get() = addresses.firstOrNull { it.startsWith("100.") } ?: addresses.firstOrNull()

    fun displayLabel(): String {
        val host = name.substringBefore('.')
        return if (os.isNotBlank()) "$host · $os" else host
    }
}

/** Pure parser so unit tests can validate real API responses without network. */
object TailscaleParsers {

    /**
     * Parses the response of GET /api/v2/tailnet/-/devices
     * (shape: {"devices":[{"id":"...","name":"phone.tailnet.ts.net","os":"android",
     *  "online":true,"addresses":["100.64.0.1", "fd7a:..."]}]}).
     * Also tolerates the newer wrapper {"node":[...]}.
     */
    fun parseDevicesJson(json: String): Result<List<TailscaleDevice>> {
        return try {
            val root = org.json.JSONObject(json)
            val array = when {
                root.has("devices") -> root.getJSONArray("devices")
                root.has("node") -> root.getJSONArray("node")
                else -> return Result.failure(IllegalStateException("Resposta sem lista de dispositivos"))
            }
            val result = mutableListOf<TailscaleDevice>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.optString("id", "")
                val name = obj.optString("name", obj.optString("dnsName", ""))
                if (name.isBlank()) continue
                val os = obj.optString("os", "")
                // Devices listed via OAuth (devices:core:read) expose
                // connectedToControl instead of the admin-only `online` flag.
                val online = obj.optBoolean("online", obj.optBoolean("connectedToControl", false))
                val lastSeen = obj.optString("lastSeen", "")
                val addresses = mutableListOf<String>()
                val addrArray = obj.optJSONArray("addresses")
                if (addrArray != null) {
                    for (j in 0 until addrArray.length()) {
                        val a = addrArray.optString(j, "")
                        // Only IPv4 Tailscale addresses are usable for ADB TCP
                        if (a.isNotBlank() && !a.contains(":")) addresses.add(a)
                    }
                }
                result.add(
                    TailscaleDevice(
                        id = id, name = name, os = os, online = online,
                        addresses = addresses, lastSeen = lastSeen
                    )
                )
            }
            Result.success(result)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /** Parses the OAuth token endpoint response: {access_token, expires_in(seconds)}. */
    fun parseTokenResponse(json: String): Result<Pair<String, Long>> {
        return try {
            val obj = org.json.JSONObject(json)
            val token = obj.optString("access_token", "")
            if (token.isBlank()) {
                Result.failure(IllegalStateException("Resposta OAuth sem access_token"))
            } else {
                Result.success(token to obj.optLong("expires_in", 3600L))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun validateApiKey(key: String): Boolean {
        val k = key.trim()
        return k.startsWith("tskey-api-") || k.startsWith("tskey-auth-") || k.length >= 20
    }
}

/**
 * Minimal Tailscale API v2 client (no third-party HTTP dependency).
 * Configure once with an API key from https://login.tailscale.com/admin/settings/api
 * and the app can list every phone/computer in the tailnet — no re-setup afterwards.
 */
class TailscaleClient {

    data class FetchResult(val devices: List<TailscaleDevice>, val message: String?)
    data class OAuthToken(val accessToken: String, val expiresAtMs: Long)

    private var cachedToken: OAuthToken? = null

    /** True when the app was built with embedded Tailscale OAuth credentials. */
    fun hasEmbeddedClient(): Boolean =
        com.revivelink.BuildConfig.TAILSCALE_CLIENT_ID.isNotBlank() &&
            com.revivelink.BuildConfig.TAILSCALE_CLIENT_SECRET.isNotBlank()

    /**
     * Mints an access token from the embedded OAuth client
     * (grant_type=client_credentials, scope devices:core:read).
     * Token is cached until 60 s before expiry (expires_in is seconds).
     */
    suspend fun fetchOAuthToken(): Result<OAuthToken> = withContext(Dispatchers.IO) {
        cachedToken?.takeIf { System.currentTimeMillis() < it.expiresAtMs }
            ?.let { return@withContext Result.success(it) }
        val clientId = com.revivelink.BuildConfig.TAILSCALE_CLIENT_ID.trim()
        val clientSecret = com.revivelink.BuildConfig.TAILSCALE_CLIENT_SECRET.trim()
        if (clientId.isBlank() || clientSecret.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Cliente OAuth não configurado neste build"))
        }
        try {
            val conn = (URL("https://api.tailscale.com/api/v2/oauth/token").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 15_000
                doOutput = true
                val auth = android.util.Base64.encodeToString("$clientId:$clientSecret".toByteArray(), android.util.Base64.NO_WRAP)
                setRequestProperty("Authorization", "Basic $auth")
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            val body = "grant_type=client_credentials&scope=devices%3Acore%3Aread"
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            try { conn.disconnect() } catch (_: Throwable) {}
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("OAuth falhou (HTTP $code): ${text.take(140)}"))
            }
            val parsed = TailscaleParsers.parseTokenResponse(text)
            if (parsed.isFailure) {
                return@withContext Result.failure(parsed.exceptionOrNull() ?: IllegalStateException("Resposta OAuth inválida"))
            }
            val (token, expiresInSec) = parsed.getOrDefault("" to 3600L)
            val result = OAuthToken(token, System.currentTimeMillis() + (expiresInSec - 60L) * 1000L)
            cachedToken = result
            Result.success(result)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /** Resolves which credential to use: explicit API key first, then embedded OAuth client. */
    suspend fun resolveBearer(apiKey: String): Result<String> {
        val key = apiKey.trim()
        if (key.isNotBlank()) return Result.success(key)
        val oauth = fetchOAuthToken()
        return oauth.map { it.accessToken }
    }

    suspend fun fetchDevices(apiKey: String, tailnet: String = "-"): FetchResult = withContext(Dispatchers.IO) {
        val tail = tailnet.trim().ifBlank { "-" }
        val bearer = resolveBearer(apiKey)
        if (bearer.isFailure) {
            return@withContext FetchResult(emptyList(), bearer.exceptionOrNull()?.message ?: "Sem credenciais Tailscale")
        }
        val key = bearer.getOrDefault("")

        val url = "https://api.tailscale.com/api/v2/tailnet/$tail/devices"
        try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val body = try {
                (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            } catch (_: Throwable) { "" }
            try { conn.disconnect() } catch (_: Throwable) {}

            when (code) {
                HttpsURLConnection.HTTP_OK -> {
                    val parsed = TailscaleParsers.parseDevicesJson(body)
                    if (parsed.isSuccess) {
                        FetchResult(parsed.getOrDefault(emptyList()), null)
                    } else {
                        FetchResult(emptyList(), parsed.exceptionOrNull()?.message ?: "Resposta inválida da API")
                    }
                }
                401, 403 -> FetchResult(emptyList(), "Credencial inválida ou sem permissão (HTTP $code).${if (apiKey.isBlank()) " O cliente embutido pode ter sido revogado." else " Gere outra chave em login.tailscale.com/admin/settings/api"}")
                429 -> FetchResult(emptyList(), "Limite de requisições da API atingido (HTTP 429). Tente novamente em instantes.")
                else -> FetchResult(emptyList(), "API Tailscale respondeu HTTP $code: ${body.take(160)}")
            }
        } catch (t: Throwable) {
            AppLogBuffer.add("Tailscale", "Falha de rede na API: ${t.message}", isError = true)
            FetchResult(emptyList(), "Falha de rede: ${t.message}. Verifique se a VPN Tailscale está ativa para acessar a API.")
        }
    }
}
