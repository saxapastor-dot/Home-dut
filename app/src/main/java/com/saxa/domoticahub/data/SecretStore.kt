package com.saxa.domoticahub.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Credenciales cifradas con una clave del Android Keystore. */
class SecretStore(private val context: Context) {

    private val prefs: SharedPreferences by lazy {
        try {
            open()
        } catch (e: Exception) {
            // La clave del Keystore se ha perdido o el fichero está corrupto: empezamos de cero.
            context.deleteSharedPreferences(FILE)
            open()
        }
    }

    private fun open(): SharedPreferences {
        val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        return EncryptedSharedPreferences.create(
            context,
            FILE,
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun get(key: String): String = prefs.getString(key, "").orEmpty()

    fun put(key: String, value: String) {
        prefs.edit().apply {
            if (value.isBlank()) remove(key) else putString(key, value)
        }.apply()
    }

    fun all(): Map<String, String> =
        prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    fun replaceAll(values: Map<String, String>) {
        prefs.edit().apply {
            clear()
            values.forEach { (k, v) -> putString(k, v) }
        }.apply()
    }

    companion object {
        private const val FILE = "hub_secrets"
        const val TUYA_ID = "tuya.accessId"
        const val TUYA_SECRET = "tuya.accessSecret"
        const val TUYA_REGION = "tuya.region"
        fun deviceKey(deviceId: String) = "device.$deviceId.secret"
    }
}
