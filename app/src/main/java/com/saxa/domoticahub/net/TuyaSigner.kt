package com.saxa.domoticahub.net

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Firma HMAC-SHA256 de Tuya OpenAPI. */
object TuyaSigner {

    fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun hmacSha256Upper(message: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(message.toByteArray(Charsets.UTF_8)).joinToString("") { "%02X".format(it) }
    }

    /** Ruta con los parámetros ordenados alfabéticamente, sin codificar. */
    fun canonicalUrl(path: String, query: Map<String, String>): String =
        if (query.isEmpty()) path
        else path + "?" + query.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }

    fun stringToSign(method: String, url: String, body: String): String =
        "${method.uppercase()}\n${sha256Hex(body)}\n\n$url"

    /** [accessToken] va vacío al pedir el token. */
    fun sign(
        accessId: String,
        secret: String,
        accessToken: String,
        timestamp: String,
        nonce: String,
        stringToSign: String
    ): String = hmacSha256Upper(accessId + accessToken + timestamp + nonce + stringToSign, secret)
}
