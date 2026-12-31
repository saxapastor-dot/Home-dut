package com.saxa.domoticahub.net

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HeaderMap
import retrofit2.http.POST
import retrofit2.http.Url
import java.io.IOException
import java.util.UUID

internal interface TuyaApi {
    @GET
    suspend fun get(@Url url: String, @HeaderMap headers: Map<String, String>): Response<ResponseBody>

    @POST
    suspend fun post(
        @Url url: String,
        @HeaderMap headers: Map<String, String>,
        @Body body: RequestBody
    ): Response<ResponseBody>
}

enum class TuyaRegion(val host: String) {
    EU("https://openapi.tuyaeu.com"),
    US("https://openapi.tuyaus.com"),
    CN("https://openapi.tuyacn.com")
}

data class TuyaCredentials(val accessId: String, val secret: String, val region: TuyaRegion) {
    val isComplete get() = accessId.isNotBlank() && secret.isNotBlank()
}

data class TuyaRemoteDevice(val id: String, val name: String, val category: String, val online: Boolean)

class TuyaException(val code: Int, message: String) : IOException("Tuya $code: $message")

class TuyaClient(http: OkHttpClient, private val credentials: () -> TuyaCredentials) {

    private val api = Retrofit.Builder()
        .baseUrl(TuyaRegion.EU.host + "/")
        .client(http)
        .build()
        .create(TuyaApi::class.java)

    private val tokenLock = Mutex()
    private var token = ""
    private var tokenExpiresAt = 0L
    private var tokenOwner: TuyaCredentials? = null

    private suspend fun accessToken(creds: TuyaCredentials): String = tokenLock.withLock {
        if (tokenOwner != creds || System.currentTimeMillis() >= tokenExpiresAt) {
            val result = send(creds, "GET", "/v1.0/token", mapOf("grant_type" to "1"), "", "") as JSONObject
            token = result.getString("access_token")
            tokenExpiresAt = System.currentTimeMillis() + (result.getLong("expire_time") - 60) * 1000
            tokenOwner = creds
        }
        token
    }

    private suspend fun send(
        creds: TuyaCredentials,
        method: String,
        path: String,
        query: Map<String, String>,
        body: String,
        accessToken: String
    ): Any? {
        val timestamp = System.currentTimeMillis().toString()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val canonical = TuyaSigner.canonicalUrl(path, query)
        val headers = buildMap {
            put("client_id", creds.accessId)
            put("sign_method", "HMAC-SHA256")
            put("t", timestamp)
            put("nonce", nonce)
            put(
                "sign",
                TuyaSigner.sign(
                    creds.accessId, creds.secret, accessToken, timestamp, nonce,
                    TuyaSigner.stringToSign(method, canonical, body)
                )
            )
            if (accessToken.isNotEmpty()) put("access_token", accessToken)
        }
        val url = (creds.region.host + path).toHttpUrl().newBuilder().apply {
            query.toSortedMap().forEach { (k, v) -> addQueryParameter(k, v) }
        }.build().toString()

        val response = if (method == "GET") {
            api.get(url, headers)
        } else {
            api.post(url, headers, body.toByteArray().toRequestBody("application/json".toMediaType()))
        }
        val text = response.body()?.string() ?: throw TuyaException(response.code(), "HTTP ${response.code()}")
        val json = JSONObject(text)
        if (!json.optBoolean("success")) {
            throw TuyaException(json.optInt("code"), json.optString("msg", "error desconocido"))
        }
        return json.opt("result")
    }

    private suspend fun call(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: String = ""
    ): Any? {
        val creds = credentials()
        if (!creds.isComplete) throw TuyaException(0, "faltan Access ID / Access Secret")
        return try {
            send(creds, method, path, query, body, accessToken(creds))
        } catch (e: TuyaException) {
            if (e.code != 1010 && e.code != 1011) throw e
            tokenExpiresAt = 0 // token caducado: se pide otro y se reintenta una vez
            send(creds, method, path, query, body, accessToken(creds))
        }
    }

    /** Comprueba las credenciales pidiendo un token nuevo. */
    suspend fun testCredentials() {
        tokenExpiresAt = 0
        accessToken(credentials())
    }

    suspend fun listDevices(): List<TuyaRemoteDevice> = try {
        listAssociated()
    } catch (e: TuyaException) {
        // Algunos proyectos solo tienen habilitada la API v2.0.
        runCatching { listProject() }.getOrElse { throw e }
    }

    private suspend fun listAssociated(): List<TuyaRemoteDevice> {
        val devices = mutableListOf<TuyaRemoteDevice>()
        var lastKey = ""
        for (page in 0 until 20) {
            val query = buildMap {
                put("size", "50")
                if (lastKey.isNotEmpty()) put("last_row_key", lastKey)
            }
            val result = call("GET", "/v1.0/iot-01/associated-users/devices", query) as JSONObject
            devices += parseDevices(result.optJSONArray("devices"))
            lastKey = result.optString("last_row_key")
            if (!result.optBoolean("has_more") || lastKey.isEmpty()) break
        }
        return devices
    }

    private suspend fun listProject(): List<TuyaRemoteDevice> =
        parseDevices(call("GET", "/v2.0/cloud/thing/device", mapOf("page_size" to "20")) as? JSONArray)

    private fun parseDevices(array: JSONArray?): List<TuyaRemoteDevice> {
        if (array == null) return emptyList()
        return (0 until array.length()).map { i ->
            val d = array.getJSONObject(i)
            TuyaRemoteDevice(
                id = d.getString("id"),
                name = d.optString("customName").ifBlank { d.optString("name", "Tuya") },
                category = d.optString("category"),
                online = d.optBoolean("online", d.optBoolean("isOnline", true))
            )
        }
    }

    /** Mapa code -> value con los "data points" del dispositivo. */
    suspend fun status(deviceId: String): Map<String, Any> {
        val array = call("GET", "/v1.0/devices/$deviceId/status") as JSONArray
        return (0 until array.length()).associate { i ->
            val item = array.getJSONObject(i)
            item.getString("code") to item.get("value")
        }
    }

    suspend fun sendCommands(deviceId: String, commands: List<Pair<String, Any>>) {
        val array = JSONArray()
        commands.forEach { (code, value) -> array.put(JSONObject().put("code", code).put("value", value)) }
        call("POST", "/v1.0/devices/$deviceId/commands", body = JSONObject().put("commands", array).toString())
    }
}
